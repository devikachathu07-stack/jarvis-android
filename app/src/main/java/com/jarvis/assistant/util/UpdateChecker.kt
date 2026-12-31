package com.jarvis.assistant.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String
)

object UpdateChecker {

    suspend fun fetchLatestRelease(repoSlug: String): Result<ReleaseInfo> =
        withContext(Dispatchers.IO) {
            try {
                val cleanRepo = repoSlug.trim().removePrefix("https://github.com/").trim('/')
                val url = URL("https://api.github.com/repos/$cleanRepo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Jarvis-Android-Updater")
                }

                val code = conn.responseCode
                if (code == 404) {
                    return@withContext Result.failure(
                        Exception("No GitHub release published yet for $cleanRepo.")
                    )
                }
                if (code !in 200..299) {
                    return@withContext Result.failure(
                        Exception("GitHub returned HTTP $code.")
                    )
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val tag = json.optString("tag_name", "unknown")
                val title = json.optString("name", tag)
                val notes = json.optString("body", "")
                val htmlUrl = json.optString("html_url", "https://github.com/$cleanRepo/releases")

                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "").ifBlank { null }
                            break
                        }
                    }
                }

                Result.success(
                    ReleaseInfo(
                        tagName = tag,
                        title = title,
                        releaseNotes = notes,
                        apkDownloadUrl = apkUrl,
                        htmlUrl = htmlUrl
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
