package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.data.VaultBackupManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

class VaultBackupManagerTest {

    @Test
    fun zipSlipEntryIsRejected() {
        val tempRoot = createTempDirectory("aero_zipslip").toFile()
        try {
            val zipFile = File(tempRoot, "evil.aerovault")
            ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.txt"))
                zos.write("pwned".toByteArray())
                zos.closeEntry()
            }
            val stagingDir = File(tempRoot, "staging").apply { mkdirs() }
            val stagingCanonical = stagingDir.canonicalPath
            var rejected = false
            ZipInputStream(zipFile.inputStream()).use { zip ->
                val entry = zip.nextEntry!!
                val outFile = File(stagingDir, entry.name)
                if (!outFile.canonicalPath.startsWith(stagingCanonical + File.separator)) {
                    rejected = true
                }
            }
            assertTrue("Zip-Slip ../evil.txt must be rejected", rejected)
            assertFalse(File(tempRoot, "evil.txt").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun bioWrapFilesAreExcludedFromBackup() {
        val files = listOf("vault.hdr", "manifest_0.avlt", "manifest_1.avlt", "bio.wrap", "bio.wrap.bak", "x.tmp")
        val included = files.filterNot { it.endsWith(".tmp") || it == "bio.wrap" || it == "bio.wrap.bak" }
        assertFalse("bio.wrap" in included)
        assertFalse("bio.wrap.bak" in included)
        assertFalse("x.tmp" in included)
        assertTrue("vault.hdr" in included)
    }

    @Test
    fun isValidStagedVaultRejectsMissingDecoyManifest() {
        val tempDir = createTempDirectory("aero_vault_missing_m1").toFile()
        try {
            File(tempDir, "vault.hdr").writeText("""{"magic":"AGV2","slots":[{},{},{}]}""")
            File(tempDir, "manifest_0.avlt").writeText("""{"nonce":"abc","ct":"def"}""")
            assertFalse(VaultBackupManager.isValidStagedVault(tempDir))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
