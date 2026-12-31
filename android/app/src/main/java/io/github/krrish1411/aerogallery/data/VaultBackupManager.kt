package io.github.krrish1411.aerogallery.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
                            val rel = file.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar)
                            if (rel.isNotEmpty() && !rel.endsWith(".tmp")) {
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
        val stagingDir = File(context.cacheDir, "vault_restore_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val stagingCanonical = stagingDir.canonicalPath
            var sawHeader = false

            context.contentResolver.openInputStream(sourceUri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val outFile = File(stagingDir, entry.name)
                            // Guard against Zip Slip path traversal
                            if (!outFile.canonicalPath.startsWith(stagingCanonical + File.separator)) {
                                return@withContext false
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out -> zip.copyTo(out) }
                            if (entry.name == "vault.hdr") sawHeader = true
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: return@withContext false

            if (!sawHeader) return@withContext false

            vaultRoot.mkdirs()
            stagingDir.walkTopDown().filter { it.isFile }.forEach { src ->
                val rel = src.canonicalPath.removePrefix(stagingCanonical).trimStart(File.separatorChar)
                val dst = File(vaultRoot, rel)
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
            val noMedia = File(vaultRoot, ".nomedia")
            if (!noMedia.exists()) noMedia.createNewFile()
            true
        } catch (_: Exception) {
            false
        } finally {
            stagingDir.deleteRecursively()
        }
    }
}
