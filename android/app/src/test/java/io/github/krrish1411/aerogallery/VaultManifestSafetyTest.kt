package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.data.VaultManifestResult
import io.github.krrish1411.aerogallery.data.VaultStorageHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class VaultManifestSafetyTest {

    @Test
    fun atomicWriteCreatesBackupAndUpdatesPrimary() {
        val dir = createTempDirectory("vault_test").toFile()
        try {
            val target = File(dir, "manifest_0.avlt")
            VaultStorageHelpers.atomicWriteText(target, "{\"v\":1}")
            assertEquals("{\"v\":1}", target.readText())

            VaultStorageHelpers.atomicWriteText(target, "{\"v\":2}")
            assertEquals("{\"v\":2}", target.readText())
            val bak = File(dir, "manifest_0.avlt.bak")
            assertTrue(bak.exists())
            assertEquals("{\"v\":1}", bak.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptManifestResultIsDistinctFromOkEmpty() {
        val ok: VaultManifestResult = VaultManifestResult.Ok(emptyList())
        val corrupt: VaultManifestResult = VaultManifestResult.Corrupt("bad json")
        assertTrue(ok is VaultManifestResult.Ok)
        assertTrue(corrupt is VaultManifestResult.Corrupt)
    }
}
