package io.github.krrish1411.aerogallery.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppNotice(
    val id: String,
    val active: Boolean,
    val title: String,
    val message: String,
    val actionLabel: String,
    val actionUrl: String,
)

data class PeoplePackAddonMeta(
    val version: String,
    val sizeBytes: Long,
    val sha256: String,
    val downloadUrl: String,
)

data class AppStatusPayload(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val downloadUrl: String,
    val changelog: List<String>,
    val notice: AppNotice?,
    val peoplePack: PeoplePackAddonMeta? = null,
)

/**
 * Zero-tracking static JSON update & notice fetcher (`meta/app-status.json`).
 * Sends NO device identifiers, NO analytics, 5s timeout.
 */
object AppStatusClient {

    private const val STATUS_URL =
        "https://raw.githubusercontent.com/krrish1411/AeroGallery/main/meta/app-status.json"

    suspend fun fetchStatus(): Result<AppStatusPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(STATUS_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "AeroGallery")
            }
            val raw = try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            parse(raw)
        }
    }

    private fun parse(raw: String): AppStatusPayload {
        val o = JSONObject(raw)
        val logArr = o.optJSONArray("changelog")
        val log = buildList {
            if (logArr != null) {
                for (i in 0 until logArr.length()) {
                    val line = logArr.optString(i).trim()
                    if (line.isNotEmpty()) add(line)
                }
            }
        }
        val n = o.optJSONObject("notice")
        val notice = if (n != null) {
            AppNotice(
                id = n.optString("id"),
                active = n.optBoolean("active", false),
                title = n.optString("title"),
                message = n.optString("message"),
                actionLabel = n.optString("actionLabel"),
                actionUrl = n.optString("actionUrl"),
            )
        } else {
            null
        }
        val pp = o.optJSONObject("optionalAddons")?.optJSONObject("peoplePack")
        val peoplePack = if (pp != null) {
            PeoplePackAddonMeta(
                version = pp.optString("version", "1.0.0"),
                sizeBytes = pp.optLong("sizeBytes", 0L),
                sha256 = pp.optString("sha256"),
                downloadUrl = pp.optString("downloadUrl"),
            )
        } else {
            null
        }
        return AppStatusPayload(
            latestVersionName = o.optString("latestVersionName", "1.0.0"),
            latestVersionCode = o.optInt("latestVersionCode", 0),
            downloadUrl = o.optString("downloadUrl"),
            changelog = log,
            notice = notice,
            peoplePack = peoplePack,
        )
    }
}
