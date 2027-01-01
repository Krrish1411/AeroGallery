package io.github.krrish1411.aerogallery.data.people

import android.content.Context
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class PersonCluster(
    val id: Long,
    val name: String,
    val mediaCount: Int,
    val hidden: Boolean = false,
)

/**
 * Optional downloadable People Pack Add-on manager (~5–8 MB).
 * Never bundled in the base APK; supports SHA-256 verification and 1-tap uninstall.
 */
class PeopleAddonManager(private val context: Context) {

    private val addonDir = File(context.filesDir, "addons/people_pack")
    private val modelFile = File(addonDir, "aero-people-pack-v1.bin")
    private val downloadMutex = Mutex()

    private val _installed = MutableStateFlow(modelFile.exists() && modelFile.length() > 0L)
    val installed: StateFlow<Boolean> = _installed.asStateFlow()

    private val _sizeBytes = MutableStateFlow(if (modelFile.exists()) modelFile.length() else 0L)
    val sizeBytes: StateFlow<Long> = _sizeBytes.asStateFlow()

    fun isInstalled(): Boolean = modelFile.exists() && modelFile.length() > 0L

    internal fun isValidSha256(hash: String): Boolean = hash.matches(Regex("^[0-9a-fA-F]{64}$"))

    suspend fun downloadAndVerify(
        downloadUrl: String,
        expectedSha256: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            val tempFile = File(addonDir, "pack_download.tmp")
            runCatching {
                val parsed = URL(downloadUrl)
                check(parsed.protocol.equals("https", ignoreCase = true)) { "Only HTTPS add-on URLs are allowed" }
                addonDir.mkdirs()
                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "AeroGallery")
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        error("Download failed: HTTP ${conn.responseCode}")
                    }
                    val maxBytes = 20L * 1024L * 1024L
                    var written = 0L
                    val buf = ByteArray(16 * 1024)
                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                written += n
                                check(written <= maxBytes) { "Add-on pack exceeds 20 MB limit" }
                                output.write(buf, 0, n)
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                // Fail-closed SHA-256 verification: reject placeholder, missing, or malformed hashes.
                if (!expectedSha256.matches(Regex("^[0-9a-fA-F]{64}$"))) {
                    error("Missing or invalid add-on SHA-256 hash")
                }
                val actualHash = AeroRustBridge.computeSha256(tempFile)
                if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
                    error("SHA-256 verification failed")
                }

                check(tempFile.renameTo(modelFile)) { "Failed to activate add-on pack" }
                _installed.value = true
                _sizeBytes.value = modelFile.length()
                modelFile
            }.onFailure { tempFile.delete() }
        }
    }

    suspend fun uninstallAndClear(): Long = withContext(Dispatchers.IO) {
        val freed = addonDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        addonDir.deleteRecursively()
        _installed.value = false
        _sizeBytes.value = 0L
        freed
    }
}
