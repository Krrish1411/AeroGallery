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

    private const val MAX_ENTRIES = 50_000
    private const val MAX_TOTAL_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB zip-bomb guard

    suspend fun exportEncryptedBackup(context: Context, destUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val vaultRoot = File(context.filesDir, ".avlt")
        if (!vaultRoot.exists() || !File(vaultRoot, "vault.hdr").exists()) return@withContext false

        runCatching {
            val rootPath = vaultRoot.canonicalPath
            context.contentResolver.openOutputStream(destUri)?.use { rawOut ->
                ZipOutputStream(rawOut).use { zip ->
                    vaultRoot.walkTopDown()
                        .filter { it.isFile }
                        .forEach { file ->
                            if (file.name.endsWith(".tmp") || file.name == "bio.wrap") return@forEach
                            val rel = file.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar)
                            if (rel.isNotEmpty()) {
                                zip.putNextEntry(ZipEntry(rel.replace(File.separatorChar, '/')))
                                FileInputStream(file).use { input -> input.copyTo(zip) }
                                zip.closeEntry()
                            }
                        }
                }
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }

    suspend fun restoreEncryptedBackup(context: Context, sourceUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val vaultRoot = File(context.filesDir, ".avlt")
        val stagingDir = File(context.filesDir, ".avlt.staging_${System.currentTimeMillis()}").apply { mkdirs() }
        val prevDir = File(context.filesDir, ".avlt.prev")
        try {
            val stagingCanonical = stagingDir.canonicalPath
            var entryCount = 0
            var totalBytes = 0L
            val copyBuf = ByteArray(16 * 1024)

            context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            entryCount++
                            if (entryCount > MAX_ENTRIES) return@withContext false
                            if (entry.name.endsWith(".tmp") || entry.name == "bio.wrap") {
                                zip.closeEntry()
                                entry = zip.nextEntry
                                continue
                            }
                            val outFile = File(stagingDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(stagingCanonical + File.separator)) {
                                return@withContext false
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out ->
                                while (true) {
                                    val n = zip.read(copyBuf)
                                    if (n <= 0) break
                                    totalBytes += n
                                    if (totalBytes > MAX_TOTAL_BYTES) return@withContext false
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
            } ?: return@withContext false

            if (!isValidStagedVault(stagingDir)) return@withContext false

            val noMedia = File(stagingDir, ".nomedia")
            if (!noMedia.exists()) noMedia.createNewFile()

            // Atomic directory swap with rollback on failure.
            if (prevDir.exists()) prevDir.deleteRecursively()
            if (vaultRoot.exists() && !vaultRoot.renameTo(prevDir)) return@withContext false
            if (!stagingDir.renameTo(vaultRoot)) {
                if (prevDir.exists()) prevDir.renameTo(vaultRoot)
                return@withContext false
            }
            prevDir.deleteRecursively()
            File(vaultRoot, "bio.wrap").delete()
            true
        } catch (_: Exception) {
            false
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

    private fun isValidStagedVault(stagingDir: File): Boolean {
        val hdrFile = File(stagingDir, "vault.hdr")
        val manifest0 = File(stagingDir, "manifest_0.avlt")
        if (!hdrFile.exists() || !manifest0.exists()) return false
        return runCatching {
            val hdr = JSONObject(hdrFile.readText())
            val m0 = JSONObject(manifest0.readText())
            val manifestValid = m0.optString("nonce").isNotBlank() && m0.optString("ct").isNotBlank()
            hdr.optString("magic") == "AGV2" && (hdr.optJSONArray("slots")?.length() ?: 0) >= 1 && manifestValid
        }.getOrDefault(false)
    }
}
