package be.veelvoer.slope.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class UpdateInfo(val version: String, val pageUrl: String, val apkUrl: String?, val notes: String, val sha256: String? = null, val sizeBytes: Long = 0)

/** Checks the public GitHub releases API. Sends no user data (generic User-Agent, no identifiers). */
@Singleton
class Updater @Inject constructor() {
    /** Returns the latest release if it is newer than [current]; null if up to date. Throws on network errors. */
    suspend fun check(current: String): UpdateInfo? = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/veelvoer/slope/releases/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "slope-update-check")
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            parse(c.inputStream.bufferedReader().readText(), current)
        } finally { c.disconnect() }
    }

    companion object {
        fun parse(body: String, current: String): UpdateInfo? {
            val o = Json.parseToJsonElement(body).jsonObject
            val tag = o["tag_name"]?.jsonPrimitive?.content ?: return null
            if (!isNewer(tag, current)) return null
            val asset = o["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
            val apk = asset?.get("browser_download_url")?.jsonPrimitive?.content
            val sha = asset?.get("digest")?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:")
            val size = asset?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
            return UpdateInfo(tag.removePrefix("v"), o["html_url"]?.jsonPrimitive?.content ?: "", apk, o["body"]?.jsonPrimitive?.contentOrNull ?: "", sha, size)
        }

        fun isNewer(tag: String, current: String): Boolean {
            fun p(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = p(tag); val b = p(current)
            for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
            return false
        }
    }
}
