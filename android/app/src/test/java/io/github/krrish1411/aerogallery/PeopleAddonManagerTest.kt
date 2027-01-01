package io.github.krrish1411.aerogallery

import android.content.Context
import io.github.krrish1411.aerogallery.data.people.PeopleAddonManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import kotlin.io.path.createTempDirectory

class PeopleAddonManagerTest {

    private fun createManager(): Pair<PeopleAddonManager, java.io.File> {
        val dir = createTempDirectory("aero_people_test").toFile()
        val ctx = Mockito.mock(Context::class.java)
        Mockito.`when`(ctx.filesDir).thenReturn(dir)
        return PeopleAddonManager(ctx) to dir
    }

    @Test
    fun rejectsNonHttpsUrlBeforeNetworkCall() = runBlocking {
        val (manager, dir) = createManager()
        try {
            val res = manager.downloadAndVerify("http://example.com/pack.bin", "a".repeat(64))
            assertTrue(res.isFailure)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectsMalformedSha256Hash() {
        val (manager, dir) = createManager()
        try {
            assertFalse(manager.isValidSha256("not-a-valid-sha256"))
            assertFalse(manager.isValidSha256(""))
            assertTrue(manager.isValidSha256("a".repeat(64)))
        } finally {
            dir.deleteRecursively()
        }
    }
}
