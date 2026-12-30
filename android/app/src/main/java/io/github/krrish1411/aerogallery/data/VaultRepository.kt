package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.UUID

data class VaultEntry(
    val uuid: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAtMs: Long,
    val nonceB64: String,
    val chunkCount: Int,
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/", ignoreCase = true) ||
            displayName.substringAfterLast('.', "").lowercase() in setOf("mp4", "mkv", "mov", "webm", "avi")
}

/**
 * Encrypted Aero Vault repository (`filesDir/.avlt/` + `.nomedia`).
 * Unified `.avlt/blobs/<uuid>/` layout (no real/ vs decoy/ folder leak),
 * AEAD-encrypted manifest files (`manifest_0.avlt`, `manifest_1.avlt`),
 * secure overwrite on wipe/delete, and streaming chunk decrypt.
 */
class VaultRepository(private val context: Context) {

    private val vaultRoot = File(context.filesDir, ".avlt").apply { mkdirs() }
    private val headerFile = File(vaultRoot, "vault.hdr")
    private val blobsDir = File(vaultRoot, "blobs").apply { mkdirs() }
    private val rng = SecureRandom()

    init {
        ensureNoMedia()
    }

    fun isConfigured(): Boolean = headerFile.exists()

    fun getEntryBlobDirPath(uuid: String): String = File(blobsDir, uuid).absolutePath

    suspend fun createVault(
        pin: String,
        recoveryKey: String,
        decoyPin: String? = null,
    ): ByteArray = withContext(Dispatchers.IO) {
        ensureNoMedia()
        blobsDir.mkdirs()

        val realMasterKey = randomBytes(KEY_LEN)
        val realSlot = wrapSlot(pin.toByteArray(Charsets.UTF_8), realMasterKey, 0L)
        val decoySlot = if (!decoyPin.isNullOrBlank()) {
            val decoyMasterKey = randomBytes(KEY_LEN)
            val slot = wrapSlot(decoyPin.toByteArray(Charsets.UTF_8), decoyMasterKey, 1L)
            saveManifestList(decoyMasterKey, isDecoy = true, emptyList())
            decoyMasterKey.fill(0)
            slot
        } else {
            JSONObject()
                .put("salt", b64(randomBytes(SALT_LEN)))
                .put("nonce", b64(randomBytes(NONCE_LEN)))
                .put("wrappedKey", b64(randomBytes(KEY_LEN + 16)))
        }
        val normalizedRec = VaultCryptoBridge.normalizeVaultRecoveryKey(recoveryKey).toByteArray(Charsets.UTF_8)
        val recoverySlot = wrapSlot(normalizedRec, realMasterKey, 2L)

        val hdr = JSONObject()
            .put("magic", "AGV2")
            .put("version", 2)
            .put("pinLen", pin.length)
            .put("slots", JSONArray().put(realSlot).put(decoySlot).put(recoverySlot))
        headerFile.writeText(hdr.toString())
        saveManifestList(realMasterKey, isDecoy = false, emptyList())
        realMasterKey
    }

    fun configuredPinLength(): Int {
        if (!headerFile.exists()) return 0
        return runCatching { JSONObject(headerFile.readText()).optInt("pinLen", 0) }.getOrDefault(0)
    }

    suspend fun unlockWithSecret(secret: String): Pair<Boolean, ByteArray>? = withContext(Dispatchers.IO) {
        if (!headerFile.exists()) return@withContext null
        val hdr = runCatching { JSONObject(headerFile.readText()) }.getOrNull() ?: return@withContext null
        val slots = hdr.optJSONArray("slots") ?: return@withContext null
        val rawBytes = secret.toByteArray(Charsets.UTF_8)
        val normRec = VaultCryptoBridge.normalizeVaultRecoveryKey(secret).toByteArray(Charsets.UTF_8)

        for (i in 0 until minOf(3, slots.length())) {
            val slot = slots.getJSONObject(i)
            val salt = unb64(slot.getString("salt"))
            val nonce = unb64(slot.getString("nonce"))
            val wrapped = unb64(slot.getString("wrappedKey"))
            val secretBytes = if (i == 2) normRec else rawBytes
            val kek = runCatching { VaultCryptoBridge.deriveVaultKey(secretBytes, salt) }.getOrNull() ?: continue
            val decrypted = runCatching {
                VaultCryptoBridge.decryptVaultChunk(kek, nonce, "AGV1_SLOT", i.toLong(), wrapped)
            }.getOrNull()
            kek.fill(0)
            if (decrypted != null && decrypted.size == KEY_LEN) {
                return@withContext (i == 1) to decrypted
            }
        }
        null
    }

    suspend fun importMediaToVault(
        sourceUri: Uri,
        displayName: String,
        masterKey: ByteArray,
        isDecoy: Boolean,
    ): VaultEntry? = withContext(Dispatchers.IO) {
        runCatching {
            blobsDir.mkdirs()
            val uuid = UUID.randomUUID().toString()
            val baseNonce = randomBytes(NONCE_LEN)
            val encDir = File(blobsDir, uuid).apply { mkdirs() }
            val mimeType = context.contentResolver.getType(sourceUri).orEmpty().ifBlank { "application/octet-stream" }
            var chunkIndex = 0L
            var totalBytes = 0L

            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val buffer = ByteArray(CHUNK_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val chunkPlain = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val encrypted = VaultCryptoBridge.encryptVaultChunk(masterKey, baseNonce, uuid, chunkIndex, chunkPlain)
                    File(encDir, "c_$chunkIndex.bin").writeBytes(encrypted)
                    if (chunkPlain !== buffer) chunkPlain.fill(0)
                    totalBytes += read
                    chunkIndex++
                }
                buffer.fill(0)
            } ?: return@withContext null

            val entry = VaultEntry(
                uuid = uuid,
                displayName = displayName.ifBlank { "Vault Item" },
                mimeType = mimeType,
                sizeBytes = totalBytes,
                addedAtMs = System.currentTimeMillis(),
                nonceB64 = b64(baseNonce),
                chunkCount = chunkIndex.toInt(),
            )
            val current = listEntries(masterKey, isDecoy).toMutableList()
            current.add(0, entry)
            saveManifestList(masterKey, isDecoy, current)
            entry
        }.getOrNull()
    }

    suspend fun listEntries(masterKey: ByteArray, isDecoy: Boolean): List<VaultEntry> = withContext(Dispatchers.IO) {
        val file = manifestFile(isDecoy)
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            val env = JSONObject(file.readText())
            val nonce = unb64(env.getString("nonce"))
            val ct = unb64(env.getString("ct"))
            val aad = if (isDecoy) "MANIFEST_1" else "MANIFEST_0"
            val plain = VaultCryptoBridge.decryptVaultChunk(masterKey, nonce, aad, 0L, ct)
            val arr = JSONArray(String(plain, Charsets.UTF_8))
            plain.fill(0)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        VaultEntry(
                            uuid = o.getString("uuid"),
                            displayName = o.getString("name"),
                            mimeType = o.optString("mime", "image/jpeg"),
                            sizeBytes = o.getLong("size"),
                            addedAtMs = o.getLong("added"),
                            nonceB64 = o.getString("nonce"),
                            chunkCount = o.getInt("chunks"),
                        ),
                    )
                }
            }.sortedByDescending { it.addedAtMs }
        }.getOrDefault(emptyList())
    }

    suspend fun decryptThumbnailToRam(
        entry: VaultEntry,
        masterKey: ByteArray,
        maxDim: Int = 360,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (entry.isVideo) return@withContext null
        var plaintext: ByteArray? = null
        try {
            val encDir = File(blobsDir, entry.uuid)
            val baseNonce = unb64(entry.nonceB64)
            val out = ByteArrayOutputStream(entry.sizeBytes.toInt().coerceIn(0, MAX_RAM_PREVIEW_BYTES))
            for (idx in 0 until entry.chunkCount) {
                if (out.size() >= MAX_RAM_PREVIEW_BYTES) break
                val dec = VaultCryptoBridge.decryptChunkAt(encDir.absolutePath, masterKey, baseNonce, entry.uuid, idx.toLong())
                out.write(dec)
                dec.fill(0)
            }
            plaintext = out.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) {
            null
        } finally {
            plaintext?.fill(0)
        }
    }

    suspend fun exportEntryToGallery(entry: VaultEntry, masterKey: ByteArray): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val encDir = File(blobsDir, entry.uuid)
            val baseNonce = unb64(entry.nonceB64)
            val writer: (java.io.OutputStream) -> Unit = { out ->
                for (idx in 0 until entry.chunkCount) {
                    val dec = VaultCryptoBridge.decryptChunkAt(encDir.absolutePath, masterKey, baseNonce, entry.uuid, idx.toLong())
                    out.write(dec)
                    dec.fill(0)
                }
            }
            val uri = if (entry.isVideo) {
                ScopedMediaWriter.insertVideo(context, entry.displayName, entry.mimeType, writer = writer)
            } else {
                ScopedMediaWriter.insertImage(context, entry.displayName, entry.mimeType, writer = writer)
            }
            uri != null
        }.getOrDefault(false)
    }

    suspend fun deleteEntry(entry: VaultEntry, masterKey: ByteArray, isDecoy: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val encDir = File(blobsDir, entry.uuid)
            encDir.walkBottomUp().forEach { f ->
                if (f.isFile) secureOverwrite(f)
                f.delete()
            }
            val remaining = listEntries(masterKey, isDecoy).filterNot { it.uuid == entry.uuid }
            saveManifestList(masterKey, isDecoy, remaining)
            true
        }.getOrDefault(false)
    }

    suspend fun wipeVault() = withContext(Dispatchers.IO) {
        vaultRoot.walkBottomUp().forEach { file ->
            if (file.isFile && file.name != ".nomedia") secureOverwrite(file)
            if (file != vaultRoot) file.delete()
        }
        ensureNoMedia()
    }

    private fun secureOverwrite(file: File) {
        runCatching {
            val len = file.length()
            if (len <= 0L) return@runCatching
            FileOutputStream(file).use { out ->
                val buf = ByteArray(minOf(len, 64L * 1024L).toInt())
                var remaining = len
                while (remaining > 0L) {
                    rng.nextBytes(buf)
                    val writeLen = minOf(remaining, buf.size.toLong()).toInt()
                    out.write(buf, 0, writeLen)
                    remaining -= writeLen
                }
                buf.fill(0)
                out.flush()
                out.fd.sync()
            }
        }
    }

    private fun saveManifestList(masterKey: ByteArray, isDecoy: Boolean, entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("uuid", e.uuid)
                    .put("name", e.displayName)
                    .put("mime", e.mimeType)
                    .put("size", e.sizeBytes)
                    .put("added", e.addedAtMs)
                    .put("nonce", e.nonceB64)
                    .put("chunks", e.chunkCount),
            )
        }
        val plain = arr.toString().toByteArray(Charsets.UTF_8)
        val nonce = randomBytes(NONCE_LEN)
        val aad = if (isDecoy) "MANIFEST_1" else "MANIFEST_0"
        val ct = VaultCryptoBridge.encryptVaultChunk(masterKey, nonce, aad, 0L, plain)
        plain.fill(0)
        val env = JSONObject().put("nonce", b64(nonce)).put("ct", b64(ct))
        manifestFile(isDecoy).writeText(env.toString())
    }

    private fun manifestFile(isDecoy: Boolean): File =
        File(vaultRoot, if (isDecoy) "manifest_1.avlt" else "manifest_0.avlt")

    private fun wrapSlot(secret: ByteArray, masterKey: ByteArray, slotId: Long): JSONObject {
        val salt = randomBytes(SALT_LEN)
        val nonce = randomBytes(NONCE_LEN)
        val kek = VaultCryptoBridge.deriveVaultKey(secret, salt)
        val wrapped = VaultCryptoBridge.encryptVaultChunk(kek, nonce, "AGV1_SLOT", slotId, masterKey)
        kek.fill(0)
        return JSONObject().put("salt", b64(salt)).put("nonce", b64(nonce)).put("wrappedKey", b64(wrapped))
    }

    private fun ensureNoMedia() {
        vaultRoot.mkdirs()
        blobsDir.mkdirs()
        val noMedia = File(vaultRoot, ".nomedia")
        if (!noMedia.exists()) noMedia.createNewFile()
    }

    private fun randomBytes(len: Int): ByteArray = ByteArray(len).also { rng.nextBytes(it) }
    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(str: String): ByteArray = Base64.decode(str, Base64.NO_WRAP)

    companion object {
        private const val KEY_LEN = 32
        private const val SALT_LEN = 16
        private const val NONCE_LEN = 24
        private const val CHUNK_SIZE = 256 * 1024
        private const val MAX_RAM_PREVIEW_BYTES = 16 * 1024 * 1024
    }
}
