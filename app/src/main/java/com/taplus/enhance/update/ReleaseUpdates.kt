package com.taplus.enhance.update

import com.taplus.enhance.config.Config
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal object ReleaseUpdates {
    const val PROJECT_URL = "https://github.com/peacegm365/TaplusEnhance"
    private const val API = "https://api.github.com/repos/peacegm365/TaplusEnhance/releases"

    data class Release(
        val versionCode: Long,
        val version: String,
        val notes: String,
        val pageUrl: String,
        val apkUrl: String?,
        val addonUrl: String?,
        val testing: Boolean,
    )

    fun route(url: String, mirror: String?): String = if (mirror == null) url else "$mirror/$url"

    fun fetch(acceptTesting: Boolean, mirror: String?): Release? {
        val connection = (URL(route("$API?per_page=100", mirror)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", Config.TAG)
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            val code = connection.responseCode
            if (code == 429 || (code == 403 && connection.getHeaderField("X-RateLimit-Remaining") == "0")) {
                error("更新接口请求次数已达上限，请稍后重试或在更新设置中更换镜像")
            }
            check(code in 200..299) { "更新服务返回 $code" }
            val json = connection.inputStream.bufferedReader().use { JSONArray(it.readText()) }
            return select(json, acceptTesting)
        } finally {
            connection.disconnect()
        }
    }

    fun select(releases: JSONArray, acceptTesting: Boolean): Release? =
        (0 until releases.length()).mapNotNull { index ->
            val json = releases.optJSONObject(index) ?: return@mapNotNull null
            if (json.optBoolean("draft")) return@mapNotNull null
            runCatching { decode(json) }.getOrNull()?.takeIf { acceptTesting || !it.testing }
        }.maxByOrNull { it.versionCode }

    fun decode(json: JSONObject): Release {
        require(!json.optBoolean("draft")) { "尚未发布" }
        // GitHub tags use <APK versionCode>-<display name>.
        val tag = json.getString("tag_name")
        val code = tag.substringBefore('-').toLongOrNull()
        val version = tag.substringAfter('-', "").removePrefix("v").trim()
        require(code != null && code > 0 && version.isNotEmpty()) { "无法识别发布版本" }
        val page = json.getString("html_url")
        require(page.startsWith("$PROJECT_URL/releases/tag/")) { "发布地址无效" }
        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apk: String? = null
        var addon: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (!url.startsWith("$PROJECT_URL/releases/download/")) continue
            if (name.startsWith("TaplusEnhance-") && name.endsWith(".apk")) apk = url
            if (name.startsWith("Taplus-AES-Magisk-v") && name.endsWith(".zip")) addon = url
        }
        return Release(code, version, json.optString("body").trim(), page, apk, addon, json.optBoolean("prerelease"))
    }
}
