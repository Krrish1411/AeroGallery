package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and restores the already-encrypted Vault directory (`filesDir/.avlt/`)
 * as a portable `.aerovault` archive. Zero plaintext is ever written to disk.
 */
object VaultBackupManager {

    sealed class VaultRestoreResult {
        object Ok : VaultRestoreResult()
        data class Error(val message: String) : VaultRestoreResult()
    }

    private const val MAX_ENTRIES = 500_000

    suspend fun exportEncryptedBackup(context: Context, destUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val vaultRoot = File(context.filesDir, ".avlt")
        if (!vaultRoot.exists() || !File(vaultRoot, "vault.hdr").exists()) return@withContext false

        runCatching {
            val rootPath = vaultRoot.canonicalPath
            context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
                ZipOutputStream(rawOut).use { zip ->
                    VaultManifestOps.withManifestLock {
                        vaultRoot.walkTopDown()
                            .filter { it.isFile }
                            .forEach { file ->
                                if (file.name.endsWith(".tmp") || file.name == "bio.wrap" || file.name == "bio.wrap.bak") return@forEach
                                val rel = file.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar)
                                if (rel.isNotEmpty()) {
                                    zip.putNextEntry(ZipEntry(rel.replace(File.separatorChar, '/')))
                                    FileInputStream(file).use { input -> input.copyTo(zip) }
                                    zip.closeEntry()
                                }
                            }
                    }
                }
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }

    suspend fun restoreEncryptedBackup(context: Context, sourceUri: Uri): Boolean =
        restoreEncryptedBackupResult(context, sourceUri) is VaultRestoreResult.Ok

    suspend fun restoreEncryptedBackupResult(context: Context, sourceUri: Uri): VaultRestoreResult = withContext(Dispatchers.IO) {
        val vaultRoot = File(context.filesDir, ".avlt")
        val stagingDir = File(context.filesDir, ".avlt.staging_${System.currentTimeMillis()}").apply { mkdirs() }
        val prevDir = File(context.filesDir, ".avlt.prev")
        val maxAllowedBytes = context.filesDir.usableSpace - 128L * 1024L * 1024L
        if (maxAllowedBytes <= 0L) {
            return@withContext VaultRestoreResult.Error("Not enough free storage to restore backup")
        }
        try {
            val stagingCanonical = stagingDir.canonicalPath
            var entryCount = 0
            var totalBytes = 0L
            val copyBuf = ByteArray(16 * 1024)

            val opened = context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            entryCount++
                            if (entryCount > MAX_ENTRIES) {
                                return@withContext VaultRestoreResult.Error("Backup contains too many files")
                            }
                            if (entry.name.endsWith(".tmp") || entry.name == "bio.wrap" || entry.name == "bio.wrap.bak") {
                                zip.closeEntry()
                                entry = zip.nextEntry
                                continue
                            }
                            val outFile = File(stagingDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(stagingCanonical + File.separator)) {
                                return@withContext VaultRestoreResult.Error("Invalid archive path")
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out ->
                                while (true) {
                                    val n = zip.read(copyBuf)
                                    if (n <= 0) break
                                    totalBytes += n
                                    if (totalBytes > maxAllowedBytes) {
                                        return@withContext VaultRestoreResult.Error("Not enough free storage to restore backup")
                                    }
                                    out.write(copyBuf, 0, n)
                                }
                                out.flush()
                                out.fd.sync()
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                true
            } ?: false

            if (!opened) return@withContext VaultRestoreResult.Error("Unable to open backup file")
            if (!isValidStagedVault(stagingDir)) {
                return@withContext VaultRestoreResult.Error("Invalid or corrupted .aerovault archive")
            }

            val noMedia = File(stagingDir, ".nomedia")
            if (!noMedia.exists()) noMedia.createNewFile()

            val swapped = VaultManifestOps.withManifestLock {
                if (prevDir.exists()) prevDir.deleteRecursively()
                if (vaultRoot.exists() && !vaultRoot.renameTo(prevDir)) return@withManifestLock false
                if (!stagingDir.renameTo(vaultRoot)) {
                    if (prevDir.exists()) prevDir.renameTo(vaultRoot)
                    return@withManifestLock false
                }
                prevDir.deleteRecursively()
                File(vaultRoot, "bio.wrap").delete()
                File(vaultRoot, "bio.wrap.bak").delete()
                true
            }
            if (swapped) VaultRestoreResult.Ok else VaultRestoreResult.Error("Failed to replace vault directory")
        } catch (_: Exception) {
            VaultRestoreResult.Error("Invalid or corrupted .aerovault archive")
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    fun recoverInterruptedRestore(context: Context) {
        val vaultRoot = File(context.filesDir, ".avlt")
        val prevDir = File(context.filesDir, ".avlt.prev")
        if (!vaultRoot.exists() && prevDir.exists()) {
            prevDir.renameTo(vaultRoot)
        } else if (vaultRoot.exists() && prevDir.exists()) {
            prevDir.deleteRecursively()
        }
        context.filesDir.listFiles { f -> f.isDirectory && f.name.startsWith(".avlt.staging_") }
            ?.forEach { it.deleteRecursively() }
    }

    internal fun isValidStagedVault(stagingDir: File): Boolean {
        val hdrFile = File(stagingDir, "vault.hdr")
        val manifest0 = File(stagingDir, "manifest_0.avlt")
        val manifest1 = File(stagingDir, "manifest_1.avlt")
        if (!hdrFile.exists() || !manifest0.exists() || !manifest1.exists()) return false
        return runCatching {
            val hdr = JSONObject(hdrFile.readText())
            val m0 = JSONObject(manifest0.readText())
            val m1 = JSONObject(manifest1.readText())
            val m0Valid = m0.optString("nonce").isNotBlank() && m0.optString("ct").isNotBlank()
            val m1Valid = m1.optString("nonce").isNotBlank() && m1.optString("ct").isNotBlank()
            hdr.optString("magic") == "AGV2" && (hdr.optJSONArray("slots")?.length() ?: 0) >= 3 && m0Valid && m1Valid
        }.getOrDefault(false)
    }
}
