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
            val resolved = resolveDirectUrl(urlStr)
            val parsed = runCatching { URL(resolved) }.getOrNull()
                ?: return@withContext LinkProbeResult.Error("Please enter a valid http:// or https:// URL")
            if (parsed.protocol.lowercase() !in setOf("http", "https") || parsed.host.isNullOrBlank()) {
                return@withContext LinkProbeResult.Error("Only http:// and https:// links are supported")
            }
            val conn = (parsed.openConnection() as? HttpURLConnection)
                ?: return@withContext LinkProbeResult.Error("Unsupported link protocol")
            conn.apply {
                requestMethod = "HEAD"
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty().lowercase()
            conn.disconnect()
            when {
                code == 401 || code == 403 -> LinkProbeResult.PrivateDriveOrDenied
                code in 200..299 && contentType.contains("text/html") && urlStr.contains("drive.google.com") ->
                    LinkProbeResult.PrivateDriveOrDenied
                code in 200..299 -> LinkProbeResult.Accessible(resolved, contentType)
                else -> LinkProbeResult.Error("HTTP $code")
            }
        }.getOrElse {
            LinkProbeResult.Error("Could not reach link — check the URL or your internet connection")
        }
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
