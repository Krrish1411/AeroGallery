package io.github.krrish1411.aerogallery.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Circular fixed-ceiling HTTP Range streaming cache (default 50 MB max).
 * Dynamically purges already-watched segments (< currentIndex - 2) and wipes
 * completely on viewer close (Zero-Trace Link Viewer invariant).
 */
class RingStreamCache(
    context: Context,
    private val maxBytes: Long = 50L * 1024L * 1024L,
) {
    private val ringDir = File(context.cacheDir, "aero_link_ring").apply { mkdirs() }
    private val segments = LinkedHashMap<Int, File>()

    private val _usedBytes = MutableStateFlow(0L)
    val usedBytes: StateFlow<Long> = _usedBytes.asStateFlow()

    fun resolveDirectUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val driveRegex = Regex("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)")
        val match = driveRegex.find(trimmed)
        return if (match != null) {
            val fileId = match.groupValues[1]
            "https://drive.google.com/uc?export=download&id=$fileId"
        } else {
            trimmed
        }
    }

    suspend fun probeLinkAccessibility(urlStr: String): LinkProbeResult = withContext(Dispatchers.IO) {
        runCatching {
            var currentUrl = resolveDirectUrl(urlStr)
            var hops = 0
            while (hops < 5) {
                val parsed = runCatching { URL(currentUrl) }.getOrNull()
                    ?: return@withContext LinkProbeResult.Error("Please enter a valid http:// or https:// URL")
                if (parsed.protocol.lowercase() !in setOf("http", "https") || parsed.host.isNullOrBlank()) {
                    return@withContext LinkProbeResult.Error("Only http:// and https:// links are supported")
                }
                if (!isPublicHost(parsed.host)) {
                    return@withContext LinkProbeResult.Error("Local or private network links are blocked")
                }
                val headRes = probeOnce(parsed, "HEAD")
                val code = headRes.first
                val contentType = headRes.second
                val location = headRes.third
                if (code in 300..399 && !location.isNullOrBlank()) {
                    currentUrl = URL(parsed, location).toString()
                    hops++
                    continue
                }
                if (code == 400 || code == 403 || code == 405) {
                    val getRes = probeOnce(parsed, "GET", rangeZero = true)
                    return@withContext mapProbeResult(getRes.first, getRes.second, currentUrl, urlStr)
                }
                return@withContext mapProbeResult(code, contentType, currentUrl, urlStr)
            }
            LinkProbeResult.Error("Too many redirects while checking link")
        }.getOrElse {
            LinkProbeResult.Error("Could not reach link — check the URL or your internet connection")
        }
    }

    internal fun isPublicHost(host: String): Boolean = runCatching {
        val addrs = InetAddress.getAllByName(host)
        addrs.isNotEmpty() && addrs.none { addr ->
            addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress ||
                addr.isAnyLocalAddress
        }
    }.getOrDefault(false)

    private fun probeOnce(url: URL, method: String, rangeZero: Boolean = false): Triple<Int, String, String?> {
        val conn = (url.openConnection() as? HttpURLConnection)
            ?: return Triple(0, "", null)
        return try {
            conn.requestMethod = method
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.instanceFollowRedirects = false
            if (rangeZero) conn.setRequestProperty("Range", "bytes=0-0")
            Triple(conn.responseCode, conn.contentType.orEmpty().lowercase(), conn.getHeaderField("Location"))
        } finally {
            conn.disconnect()
        }
    }

    private fun mapProbeResult(code: Int, contentType: String, resolved: String, rawUrl: String): LinkProbeResult = when {
        code == 401 || code == 403 -> LinkProbeResult.PrivateDriveOrDenied
        code in 200..299 && contentType.contains("text/html") && rawUrl.contains("drive.google.com") ->
            LinkProbeResult.PrivateDriveOrDenied
        code in 200..299 -> LinkProbeResult.Accessible(resolved, contentType)
        else -> LinkProbeResult.Error("HTTP $code")
    }

    fun recordTransferredBytes(bytes: Long) {
        if (bytes <= 0L) return
        _usedBytes.update { current -> (current + bytes).coerceAtMost(maxBytes) }
    }

    suspend fun recordSegment(index: Int, file: File) = withContext(Dispatchers.IO) {
        segments[index] = file
        if (segments.size > 3) {
            purgeBeforeSegment(index)
        } else {
            enforceCeiling()
        }
    }

    suspend fun purgeBeforeSegment(activeIndex: Int) = withContext(Dispatchers.IO) {
        val cutoff = activeIndex - 2
        val staleKeys = segments.keys.filter { it < cutoff }
        staleKeys.forEach { key ->
            segments.remove(key)?.delete()
        }
        enforceCeiling()
    }

    fun purgeAllBlocking() {
        runCatching {
            segments.clear()
            ringDir.listFiles()?.forEach { it.deleteRecursively() }
            _usedBytes.value = 0L
        }
    }

    suspend fun purgeAll() = withContext(Dispatchers.IO) {
        purgeAllBlocking()
    }

    private fun enforceCeiling() {
        var total = ringDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val iter = segments.entries.iterator()
        while (total > maxBytes && iter.hasNext()) {
            val entry = iter.next()
            total -= entry.value.length()
            entry.value.delete()
            iter.remove()
        }
        _usedBytes.value = total.coerceAtLeast(0L)
    }

    sealed interface LinkProbeResult {
        data class Accessible(val resolvedUrl: String, val contentType: String) : LinkProbeResult
        data object PrivateDriveOrDenied : LinkProbeResult
        data class Error(val message: String) : LinkProbeResult
    }
}
