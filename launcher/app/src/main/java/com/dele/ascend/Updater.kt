package com.dele.ascend

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val versionName: String, val versionCode: Int, val pageUrl: String, val apkUrl: String?)

/** Asks GitHub for the newest release. Tags look like v1.0.<build number>. */
object Updater {
    fun fetchLatest(repo: String): UpdateInfo? = runCatching {
        val conn = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        if (conn.responseCode != 200) return@runCatching null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tag = json.getString("tag_name")
        val code = tag.substringAfterLast('.').toIntOrNull() ?: return@runCatching null
        var apk: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) apk = a.getString("browser_download_url")
            }
        }
        UpdateInfo(tag, code, json.getString("html_url"), apk)
    }.getOrNull()
}
