package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal object VaultManifestOps {

    private const val NONCE_LEN = 24
    private const val CHUNK_SIZE = 256 * 1024
    private const val ENTRY_META_CHUNK_INDEX: Long = Long.MAX_VALUE
    private val manifestLock = ReentrantLock()

    inline fun <T> withManifestLock(block: () -> T): T = manifestLock.withLock(block)

    fun manifestFile(vaultRoot: File, isDecoy: Boolean): File =
        File(vaultRoot, if (isDecoy) "manifest_1.avlt" else "manifest_0.avlt")

    fun parseManifestFile(file: File, masterKey: ByteArray, aad: String): List<VaultEntry>? = runCatching {
        val env = JSONObject(file.readText())
        val nonce = Base64.decode(env.getString("nonce"), Base64.NO_WRAP)
        val ct = Base64.decode(env.getString("ct"), Base64.NO_WRAP)
        val plain = VaultCryptoBridge.decryptVaultChunk(masterKey, nonce, aad, 0L, ct)
        try {
            val arr = JSONArray(String(plain, Charsets.UTF_8))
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
        } finally {
            plain.fill(0)
        }
    }.getOrNull()

    fun saveManifestList(
        vaultRoot: File,
        masterKey: ByteArray,
        isDecoy: Boolean,
        entries: List<VaultEntry>,
        rng: SecureRandom,
    ) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("uuid", e.uuid).put("name", e.displayName).put("mime", e.mimeType)
                    .put("size", e.sizeBytes).put("added", e.addedAtMs)
                    .put("nonce", e.nonceB64).put("chunks", e.chunkCount),
            )
        }
        val plain = arr.toString().toByteArray(Charsets.UTF_8)
        val nonce = ByteArray(NONCE_LEN).also { rng.nextBytes(it) }
        val aad = if (isDecoy) "MANIFEST_1" else "MANIFEST_0"
        val ct = VaultCryptoBridge.encryptVaultChunk(masterKey, nonce, aad, 0L, plain)
        plain.fill(0)
        val env = JSONObject()
            .put("nonce", Base64.encodeToString(nonce, Base64.NO_WRAP))
            .put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
        VaultStorageHelpers.atomicWriteText(manifestFile(vaultRoot, isDecoy), env.toString())
    }

    fun listEntriesResult(vaultRoot: File, masterKey: ByteArray, isDecoy: Boolean): VaultManifestResult {
        val primary = manifestFile(vaultRoot, isDecoy)
        val backup = File(vaultRoot, "${primary.name}.bak")
        if (!primary.exists() && !backup.exists()) {
            return VaultManifestResult.Ok(emptyList())
        }
        val aad = if (isDecoy) "MANIFEST_1" else "MANIFEST_0"
        val primaryParsed = if (primary.exists()) parseManifestFile(primary, masterKey, aad) else null
        if (primaryParsed != null) return VaultManifestResult.Ok(primaryParsed)

        val backupParsed = if (backup.exists()) parseManifestFile(backup, masterKey, aad) else null
        if (backupParsed != null) {
            // Auto-repair corrupt primary without overwriting the good backup file.
            runCatching {
                val repairTmp = File(vaultRoot, "${primary.name}.repair.tmp")
                java.io.FileOutputStream(repairTmp).use { out ->
                    out.write(backup.readBytes())
                    out.flush()
                    out.fd.sync()
                }
                if (!repairTmp.renameTo(primary)) {
                    repairTmp.copyTo(primary, overwrite = true)
                    repairTmp.delete()
                }
            }
            return VaultManifestResult.Ok(backupParsed)
        }

        return VaultManifestResult.Corrupt("Unable to decrypt or parse vault manifest")
    }

    fun importMediaBlocking(
        context: Context,
        vaultRoot: File,
        blobsDir: File,
        sourceUri: Uri,
        displayName: String,
        masterKey: ByteArray,
        isDecoy: Boolean,
        rng: SecureRandom,
    ): VaultEntry? {
        if (masterKey.all { it == 0.toByte() }) return null
        val localKey = masterKey.copyOf()
        val uuid = UUID.randomUUID().toString()
        val encDir = File(blobsDir, uuid)
        return try {
            val preCheck = withManifestLock { listEntriesResult(vaultRoot, localKey, isDecoy) }
            if (preCheck is VaultManifestResult.Corrupt) return null
            blobsDir.mkdirs()
            encDir.mkdirs()

            val baseNonce = ByteArray(NONCE_LEN).also { rng.nextBytes(it) }
            val resolvedName = VaultStorageHelpers.resolveDisplayName(context, sourceUri, displayName)
            val mimeType = context.contentResolver.getType(sourceUri).orEmpty().ifBlank { "application/octet-stream" }
            var chunkIndex = 0L
            var totalBytes = 0L

            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val buffer = ByteArray(CHUNK_SIZE)
                while (true) {
                    val read = VaultStorageHelpers.readFullChunk(input, buffer)
                    if (read <= 0) break
                    val chunkPlain = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val encrypted = VaultCryptoBridge.encryptVaultChunk(localKey, baseNonce, uuid, chunkIndex, chunkPlain)
                    File(encDir, "c_$chunkIndex.bin").writeBytes(encrypted)
                    if (chunkPlain !== buffer) chunkPlain.fill(0)
                    totalBytes += read
                    chunkIndex++
                }
                buffer.fill(0)
            } ?: run {
                encDir.deleteRecursively()
                return null
            }

            if (chunkIndex == 0L) {
                encDir.deleteRecursively()
                return null
            }

            VaultCryptoBridge.decryptChunkAt(encDir.absolutePath, localKey, baseNonce, uuid, 0L).fill(0)

            val entry = VaultEntry(
                uuid = uuid,
                displayName = resolvedName,
                mimeType = mimeType,
                sizeBytes = totalBytes,
                addedAtMs = System.currentTimeMillis(),
                nonceB64 = Base64.encodeToString(baseNonce, Base64.NO_WRAP),
                chunkCount = chunkIndex.toInt(),
            )
            val metaPlain = JSONObject()
                .put("name", entry.displayName)
                .put("mime", entry.mimeType)
                .put("size", entry.sizeBytes)
                .toString()
                .toByteArray(Charsets.UTF_8)
            val metaCt = VaultCryptoBridge.encryptVaultChunk(localKey, baseNonce, "${uuid}_META", ENTRY_META_CHUNK_INDEX, metaPlain)
            metaPlain.fill(0)
            File(encDir, "entry.json").writeBytes(metaCt)

            val committed = withManifestLock {
                when (val fresh = listEntriesResult(vaultRoot, localKey, isDecoy)) {
                    is VaultManifestResult.Corrupt -> false
                    is VaultManifestResult.Ok -> {
                        val updated = listOf(entry) + fresh.entries
                        saveManifestList(vaultRoot, localKey, isDecoy, updated, rng)
                        true
                    }
                }
            }
            if (!committed) {
                encDir.deleteRecursively()
                return null
            }
            entry
        } catch (_: Exception) {
            encDir.deleteRecursively()
            null
        } finally {
            localKey.fill(0)
        }
    }
}
