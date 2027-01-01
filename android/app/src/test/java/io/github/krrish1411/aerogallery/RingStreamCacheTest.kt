package io.github.krrish1411.aerogallery

import android.content.Context
import io.github.krrish1411.aerogallery.data.RingStreamCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import kotlin.io.path.createTempDirectory

class RingStreamCacheTest {

    private fun createCache(): Pair<RingStreamCache, java.io.File> {
        val dir = createTempDirectory("aero_ring_test").toFile()
        val ctx = Mockito.mock(Context::class.java)
        Mockito.`when`(ctx.cacheDir).thenReturn(dir)
        return RingStreamCache(ctx) to dir
    }

    @Test
    fun rejectsLoopbackPrivateAndLinkLocalHosts() {
        val (cache, dir) = createCache()
        try {
            assertFalse(cache.isPublicHost("127.0.0.1"))
            assertFalse(cache.isPublicHost("192.168.1.1"))
            assertFalse(cache.isPublicHost("10.0.0.1"))
            assertFalse(cache.isPublicHost("169.254.169.254"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectsFileSchemeUrl() = runBlocking {
        val (cache, dir) = createCache()
        try {
            val res = cache.probeLinkAccessibility("file:///etc/passwd")
            assertTrue(res is RingStreamCache.LinkProbeResult.Error)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rewritesGoogleDriveShareUrl() {
        val (cache, dir) = createCache()
        try {
            val resolved = cache.resolveDirectUrl("https://drive.google.com/file/d/ABC123xyz/view?usp=sharing")
            assertTrue(resolved.contains("ABC123xyz"))
            assertTrue(resolved.contains("uc?export=download&id=ABC123xyz"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
