package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import io.github.krrish1411.aerogallery.ui.vault.VaultLockoutHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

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
 * Unified `.avlt/blobs/<uuid>/` layout, atomic AEAD manifests with `.bak` recovery,
 * key-copy isolation during import, full 256 KB chunk buffering, and decoy-isolated wipe.
 */
class VaultRepository(private val context: Context) {

    private val vaultRoot = File(context.filesDir, ".avlt").apply { mkdirs() }
    private val headerFile = File(vaultRoot, "vault.hdr")
    private val blobsDir = File(vaultRoot, "blobs").apply { mkdirs() }
    private val rng = SecureRandom()
    private val previewDecryptSemaphore = Semaphore(2)

    private class ZeroingByteArrayOutputStream(size: Int) : ByteArrayOutputStream(size) {
        fun rawBuf(): ByteArray = buf
        fun wipe() { buf.fill(0) }
    }

    init {
        ensureNoMedia()
    }

    fun isConfigured(): Boolean = headerFile.exists() || File(vaultRoot, "${headerFile.name}.bak").exists()

    private fun readHeaderJson(): JSONObject? {
        val primary = if (headerFile.exists()) runCatching { JSONObject(headerFile.readText()) }.getOrNull() else null
        if (primary != null && primary.optString("magic") == "AGV2") return primary
        val bak = File(vaultRoot, "${headerFile.name}.bak")
        return if (bak.exists()) runCatching { JSONObject(bak.readText()) }.getOrNull()?.takeIf { it.optString("magic") == "AGV2" } else null
    }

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
        val decoyMasterKey = randomBytes(KEY_LEN)
        val decoySlot = if (!decoyPin.isNullOrBlank()) {
            wrapSlot(decoyPin.toByteArray(Charsets.UTF_8), decoyMasterKey, 1L)
        } else {
            JSONObject()
                .put("salt", b64(randomBytes(SALT_LEN)))
                .put("nonce", b64(randomBytes(NONCE_LEN)))
                .put("wrappedKey", b64(randomBytes(KEY_LEN + 16)))
        }
        // Always initialize BOTH manifests so decoy existence is never leaked on disk.
        VaultManifestOps.saveManifestList(vaultRoot, decoyMasterKey, isDecoy = true, emptyList(), rng)
        decoyMasterKey.fill(0)

        val normalizedRec = VaultCryptoBridge.normalizeVaultRecoveryKey(recoveryKey).toByteArray(Charsets.UTF_8)
        val recoverySlot = wrapSlot(normalizedRec, realMasterKey, 2L)

        val hdr = JSONObject()
            .put("magic", "AGV2")
            .put("version", 2)
            .put("slots", JSONArray().put(realSlot).put(decoySlot).put(recoverySlot))
        VaultStorageHelpers.atomicWriteText(headerFile, hdr.toString())
        VaultManifestOps.saveManifestList(vaultRoot, realMasterKey, isDecoy = false, emptyList(), rng)
        realMasterKey
    }

    suspend fun unlockWithSecret(secret: String): Pair<Boolean, ByteArray>? = withContext(Dispatchers.IO) {
        val hdr = readHeaderJson() ?: return@withContext null
        val slots = hdr.optJSONArray("slots") ?: return@withContext null
        val rawBytes = secret.toByteArray(Charsets.UTF_8)
        val normRec = VaultCryptoBridge.normalizeVaultRecoveryKey(secret).toByteArray(Charsets.UTF_8)
        try {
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
        } finally {
            rawBytes.fill(0)
            normRec.fill(0)
        }
    }

    suspend fun changePin(currentPin: String, newPin: String, isDecoy: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isConfigured() || newPin.length < 6) return@withContext false
        val unlocked = unlockWithSecret(currentPin) ?: return@withContext false
        if (unlocked.first != isDecoy) {
            unlocked.second.fill(0)
            return@withContext false
        }
        val slotIdx = if (isDecoy) 1 else 0
        val hdr = readHeaderJson() ?: run {
            unlocked.second.fill(0)
            return@withContext false
        }
        val slots = hdr.optJSONArray("slots") ?: run {
            unlocked.second.fill(0)
            return@withContext false
        }
        val newPinBytes = newPin.toByteArray(Charsets.UTF_8)
        val newSlot = try { wrapSlot(newPinBytes, unlocked.second, slotIdx.toLong()) } finally { newPinBytes.fill(0) }
        slots.put(slotIdx, newSlot)
        hdr.put("slots", slots)
        unlocked.second.fill(0)
        VaultStorageHelpers.atomicWriteText(headerFile, hdr.toString())
        if (!isDecoy) {
            File(vaultRoot, "bio.wrap").delete()
            File(vaultRoot, "bio.wrap.bak").delete()
        }
        true
    }

    suspend fun importMediaToVault(
        sourceUri: Uri,
        displayName: String,
        masterKey: ByteArray,
        isDecoy: Boolean,
    ): VaultEntry? = withContext(Dispatchers.IO) {
        VaultManifestOps.importMediaBlocking(context, vaultRoot, blobsDir, sourceUri, displayName, masterKey, isDecoy, rng)
    }

    suspend fun listEntriesResult(masterKey: ByteArray, isDecoy: Boolean): VaultManifestResult = withContext(Dispatchers.IO) {
        VaultManifestOps.listEntriesResult(vaultRoot, masterKey, isDecoy)
    }

    suspend fun listEntries(masterKey: ByteArray, isDecoy: Boolean): List<VaultEntry> =
        when (val res = listEntriesResult(masterKey, isDecoy)) {
            is VaultManifestResult.Ok -> res.entries
            is VaultManifestResult.Corrupt -> emptyList()
        }

    suspend fun decryptThumbnailToRam(
        entry: VaultEntry,
        masterKey: ByteArray,
        maxDim: Int = 360,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (entry.isVideo || entry.sizeBytes > MAX_RAM_PREVIEW_BYTES) return@withContext null
        previewDecryptSemaphore.withPermit {
            val out = ZeroingByteArrayOutputStream(entry.sizeBytes.toInt().coerceIn(0, MAX_RAM_PREVIEW_BYTES))
            try {
                val encDir = File(blobsDir, entry.uuid)
                val baseNonce = unb64(entry.nonceB64)
                for (idx in 0 until entry.chunkCount) {
                    if (out.size() >= MAX_RAM_PREVIEW_BYTES) break
                    val dec = VaultCryptoBridge.decryptChunkAt(encDir.absolutePath, masterKey, baseNonce, entry.uuid, idx.toLong())
                    out.write(dec)
                    dec.fill(0)
                }
                val buf = out.rawBuf()
                val len = out.size()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(buf, 0, len, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(buf, 0, len, BitmapFactory.Options().apply { inSampleSize = sample })
                if (bmp != null) VaultStorageHelpers.applyExifOrientation(bmp, buf) else null
            } catch (_: Exception) {
                null
            } finally {
                out.wipe()
            }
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
            val removed = VaultManifestOps.withManifestLock {
                when (val res = VaultManifestOps.listEntriesResult(vaultRoot, masterKey, isDecoy)) {
                    is VaultManifestResult.Corrupt -> false
                    is VaultManifestResult.Ok -> {
                        val remaining = res.entries.filterNot { it.uuid == entry.uuid }
                        VaultManifestOps.saveManifestList(vaultRoot, masterKey, isDecoy, remaining, rng)
                        true
                    }
                }
            }
            if (!removed) return@withContext false
            val encDir = File(blobsDir, entry.uuid)
            encDir.walkBottomUp().forEach { f ->
                if (f.isFile) VaultStorageHelpers.secureOverwriteFile(f, rng)
                f.delete()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun wipeVault(isDecoy: Boolean = false, masterKey: ByteArray = ByteArray(0)) = withContext(Dispatchers.IO) {
        if (isDecoy) {
            val entries = VaultManifestOps.withManifestLock {
                val res = if (masterKey.isNotEmpty()) {
                    VaultManifestOps.listEntriesResult(vaultRoot, masterKey, isDecoy = true)
                } else {
                    VaultManifestResult.Ok(emptyList())
                }
                val list = if (res is VaultManifestResult.Ok) res.entries else emptyList()
                val m1 = VaultManifestOps.manifestFile(vaultRoot, isDecoy = true)
                val m1Bak = File(vaultRoot, "${m1.name}.bak")
                if (m1.exists()) { VaultStorageHelpers.secureOverwriteFile(m1, rng); m1.delete() }
                if (m1Bak.exists()) { VaultStorageHelpers.secureOverwriteFile(m1Bak, rng); m1Bak.delete() }
                if (masterKey.isNotEmpty() && masterKey.any { it != 0.toByte() }) {
                    VaultManifestOps.saveManifestList(vaultRoot, masterKey, isDecoy = true, emptyList(), rng)
                }
                list
            }
            entries.forEach { entry ->
                File(blobsDir, entry.uuid).walkBottomUp().forEach { f ->
                    if (f.isFile) VaultStorageHelpers.secureOverwriteFile(f, rng)
                    f.delete()
                }
            }
        } else {
            VaultManifestOps.withManifestLock {
                vaultRoot.walkBottomUp().forEach { file ->
                    if (file.isFile && file.name != ".nomedia") VaultStorageHelpers.secureOverwriteFile(file, rng)
                    if (file != vaultRoot) file.delete()
                }
                ensureNoMedia()
            }
            runCatching {
                val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (ks.containsAlias("aero_vault_biometric_mk")) ks.deleteEntry("aero_vault_biometric_mk")
            }
            VaultLockoutHelper.clear(context)
        }
    }

    private fun wrapSlot(secret: ByteArray, masterKey: ByteArray, slotId: Long): JSONObject {
        val salt = randomBytes(SALT_LEN)
        val nonce = randomBytes(NONCE_LEN)
        val kek = VaultCryptoBridge.deriveVaultKey(secret, salt)
        val wrapped = VaultCryptoBridge.encryptVaultChunk(kek, nonce, "AGV1_SLOT", slotId, masterKey)
        kek.fill(0)
        return JSONObject().put("salt", b64(salt)).put("nonce", b64(nonce)).put("wrappedKey", b64(wrapped))
    }

    private fun ensureNoMedia() {
        vaultRoot.mkdirs(); blobsDir.mkdirs()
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
        private const val MAX_RAM_PREVIEW_BYTES = 32 * 1024 * 1024
    }
}
