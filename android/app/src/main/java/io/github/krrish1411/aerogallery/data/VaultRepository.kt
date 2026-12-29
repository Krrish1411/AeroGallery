package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.UUID

data class VaultEntry(
    val uuid: String,
    val displayName: String,
    val sizeBytes: Long,
    val addedAtMs: Long,
    val nonceB64: String,
    val chunkCount: Int,
)

/**
 * Persistent encrypted Aero Vault repository (`filesDir/.avlt/` + `.nomedia`).
 * Stores 3 fixed-size opaque header slots (real, decoy, recovery) and encrypts
 * imported media in 256 KB authenticated chunks. Plaintext never touches disk.
 */
class VaultRepository(private val context: Context) {

    private val vaultRoot = File(context.filesDir, ".avlt").apply { mkdirs() }
    private val headerFile = File(vaultRoot, "vault.hdr")
    private val realDir = File(vaultRoot, "real")
    private val decoyDir = File(vaultRoot, "decoy")
    private val rng = SecureRandom()

    init {
        ensureNoMedia()
    }

    fun isConfigured(): Boolean = headerFile.exists()

    suspend fun createVault(
        pin: String,
        recoveryKey: String,
        decoyPin: String? = null,
    ): ByteArray = withContext(Dispatchers.IO) {
        ensureNoMedia()
        realDir.mkdirs()
        decoyDir.mkdirs()

        val realMasterKey = randomBytes(KEY_LEN)
        val realSlot = wrapSlot(pin.toByteArray(Charsets.UTF_8), realMasterKey, 0L)
        val decoySlot = if (!decoyPin.isNullOrBlank()) {
            val decoyMasterKey = randomBytes(KEY_LEN)
            val slot = wrapSlot(decoyPin.toByteArray(Charsets.UTF_8), decoyMasterKey, 1L)
            decoyMasterKey.fill(0)
            slot
        } else {
            // Cryptographically random opaque dummy slot of identical length
            JSONObject()
                .put("salt", b64(randomBytes(SALT_LEN)))
                .put("nonce", b64(randomBytes(NONCE_LEN)))
                .put("wrappedKey", b64(randomBytes(KEY_LEN + 16)))
        }
        val normalizedRec = normalizeRecovery(recoveryKey).toByteArray(Charsets.UTF_8)
        val recoverySlot = wrapSlot(normalizedRec, realMasterKey, 2L)

        val hdr = JSONObject()
            .put("magic", "AGV1")
            .put("version", 1)
            .put("slots", JSONArray().put(realSlot).put(decoySlot).put(recoverySlot))
        headerFile.writeText(hdr.toString())
        realMasterKey
    }

    suspend fun unlockWithSecret(secret: String): Pair<Boolean, ByteArray>? = withContext(Dispatchers.IO) {
        if (!headerFile.exists()) return@withContext null
        val hdr = runCatching { JSONObject(headerFile.readText()) }.getOrNull() ?: return@withContext null
        val slots = hdr.optJSONArray("slots") ?: return@withContext null
        val rawCandidates = listOf(
            secret.toByteArray(Charsets.UTF_8),
            normalizeRecovery(secret).toByteArray(Charsets.UTF_8),
        )

        for (i in 0 until minOf(3, slots.length())) {
            val slot = slots.getJSONObject(i)
            val salt = unb64(slot.getString("salt"))
            val nonce = unb64(slot.getString("nonce"))
            val wrapped = unb64(slot.getString("wrappedKey"))
            val secretBytes = if (i == 2) rawCandidates[1] else rawCandidates[0]
            val kek = VaultCryptoBridge.deriveVaultKey(secretBytes, salt)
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
            val storeDir = (if (isDecoy) decoyDir else realDir).apply { mkdirs() }
            val uuid = UUID.randomUUID().toString()
            val baseNonce = randomBytes(NONCE_LEN)
            val encDir = File(storeDir, uuid).apply { mkdirs() }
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
                sizeBytes = totalBytes,
                addedAtMs = System.currentTimeMillis(),
                nonceB64 = b64(baseNonce),
                chunkCount = chunkIndex.toInt(),
            )
            saveManifestEntry(storeDir, entry)
            entry
        }.getOrNull()
    }

    suspend fun listEntries(isDecoy: Boolean): List<VaultEntry> = withContext(Dispatchers.IO) {
        val manifest = File(if (isDecoy) decoyDir else realDir, "manifest.json")
        if (!manifest.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(manifest.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        VaultEntry(
                            uuid = o.getString("uuid"),
                            displayName = o.getString("name"),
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
        isDecoy: Boolean,
        maxDim: Int = 320,
    ): Bitmap? = withContext(Dispatchers.IO) {
        var plaintext: ByteArray? = null
        try {
            val encDir = File(if (isDecoy) decoyDir else realDir, entry.uuid)
            val baseNonce = unb64(entry.nonceB64)
            val out = ByteArrayOutputStream(entry.sizeBytes.toInt().coerceIn(0, 16 * 1024 * 1024))
            for (idx in 0 until entry.chunkCount) {
                val chunkFile = File(encDir, "c_$idx.bin")
                if (!chunkFile.exists()) return@withContext null
                val dec = VaultCryptoBridge.decryptVaultChunk(masterKey, baseNonce, entry.uuid, idx.toLong(), chunkFile.readBytes())
                out.write(dec)
                dec.fill(0)
            }
            plaintext = out.toByteArray()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, opts)
        } catch (_: Exception) {
            null
        } finally {
            plaintext?.fill(0)
        }
    }

    suspend fun wipeVault() = withContext(Dispatchers.IO) {
        vaultRoot.walkBottomUp().forEach { file ->
            if (file.isFile && file.name != ".nomedia") {
                runCatching { file.writeBytes(ByteArray(0)) }
            }
            if (file != vaultRoot) file.delete()
        }
        ensureNoMedia()
    }

    private fun saveManifestEntry(storeDir: File, entry: VaultEntry) {
        val manifest = File(storeDir, "manifest.json")
        val arr = if (manifest.exists()) runCatching { JSONArray(manifest.readText()) }.getOrElse { JSONArray() } else JSONArray()
        arr.put(
            JSONObject()
                .put("uuid", entry.uuid)
                .put("name", entry.displayName)
                .put("size", entry.sizeBytes)
                .put("added", entry.addedAtMs)
                .put("nonce", entry.nonceB64)
                .put("chunks", entry.chunkCount),
        )
        manifest.writeText(arr.toString())
    }

    private fun wrapSlot(secret: ByteArray, masterKey: ByteArray, slotId: Long): JSONObject {
        val salt = randomBytes(SALT_LEN)
        val nonce = randomBytes(NONCE_LEN)
        val kek = VaultCryptoBridge.deriveVaultKey(secret, salt)
        val wrapped = VaultCryptoBridge.encryptVaultChunk(kek, nonce, "AGV1_SLOT", slotId, masterKey)
        kek.fill(0)
        return JSONObject()
            .put("salt", b64(salt))
            .put("nonce", b64(nonce))
            .put("wrappedKey", b64(wrapped))
    }

    private fun ensureNoMedia() {
        vaultRoot.mkdirs()
        val noMedia = File(vaultRoot, ".nomedia")
        if (!noMedia.exists()) noMedia.createNewFile()
    }

    private fun normalizeRecovery(input: String): String =
        input.trim().uppercase().filter { it.isLetterOrDigit() }

    private fun randomBytes(len: Int): ByteArray = ByteArray(len).also { rng.nextBytes(it) }
    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(str: String): ByteArray = Base64.decode(str, Base64.NO_WRAP)

    companion object {
        private const val KEY_LEN = 32
        private const val SALT_LEN = 16
        private const val NONCE_LEN = 24
        private const val CHUNK_SIZE = 256 * 1024
    }
}
