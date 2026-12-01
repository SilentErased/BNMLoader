package dev.bnmloader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class rel_entry(val tag: String, val url: String)

object Github {
    private const val api_releases = "https://api.github.com/repos/SilentErased/BNMExplorer/releases?per_page=100"
    private const val api_latest = "https://api.github.com/repos/SilentErased/BNMExplorer/releases/latest"
    private const val direct_url = "https://github.com/SilentErased/BNMExplorer/releases/latest/download/libBNMExplorer.so"
    private const val asset_name = "libBNMExplorer.so"
    private const val cfg_file = "version.cfg"

    fun current_version(ctx: Context): String {
        val f = File(ctx.filesDir, cfg_file)
        if (!f.exists()) return "auto"
        return try {
            f.readText().trim().split("\n").associate { line ->
                val i = line.indexOf('=')
                if (i > 0) line.substring(0, i) to line.substring(i + 1) else line to ""
            }["version"] ?: "auto"
        } catch (e: Exception) {
            "auto"
        }
    }

    fun save_version(ctx: Context, v: String) {
        File(ctx.filesDir, cfg_file).writeText("version=$v\n")
    }

    fun releases_list(log: (String) -> Unit): List<rel_entry> {
        val out = ArrayList<rel_entry>()
        try {
            val conn = URL(api_releases).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "BNMLoader")
            val code = conn.responseCode
            if (code != 200) {
                log("github api responded $code")
                return out
            }
            val body = conn.inputStream.readBytes().decodeToString()
            conn.disconnect()
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val rel = arr.getJSONObject(i)
                val assets = rel.getJSONArray("assets")
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.getString("name") == asset_name) {
                        out.add(rel_entry(rel.getString("tag_name"), a.getString("browser_download_url")))
                        break
                    }
                }
            }
        } catch (e: Exception) {
            log("github api failed: ${e.message}")
        }
        return out
    }

    fun fetch_lib(cache: File, version: String, log: (String) -> Unit): File {
        var tag = ""
        var url = ""
        if (version == "auto") {
            try {
                val conn = URL(api_latest).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "BNMLoader")
                if (conn.responseCode == 200) {
                    val json = JSONObject(conn.inputStream.readBytes().decodeToString())
                    tag = json.optString("tag_name", "")
                    val assets = json.getJSONArray("assets")
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.getString("name") == asset_name) {
                            url = a.getString("browser_download_url")
                            break
                        }
                    }
                } else {
                    log("github api responded ${conn.responseCode}")
                }
                conn.disconnect()
            } catch (e: Exception) {
                log("github api failed: ${e.message}")
            }
            if (url.isEmpty()) url = direct_url
            log(if (tag.isNotEmpty()) "latest release: $tag" else "using latest release")
        } else {
            val list = releases_list(log)
            val entry = list.firstOrNull { it.tag == version }
            if (entry == null) {
                log("version $version not found - using latest instead")
                return fetch_lib(cache, "auto", log)
            }
            url = entry.url
            tag = entry.tag
            log("using release $tag")
        }
        try {
            val tmp = File(cache.parentFile, "lib_download.tmp")
            download(url, tmp)
            check(tmp.length() > 1024) { "downloaded file is too small" }
            tmp.copyTo(cache, overwrite = true)
            tmp.delete()
            log("downloaded ${format_size(cache.length())}")
        } catch (e: Exception) {
            File(cache.parentFile, "lib_download.tmp").delete()
            if (!cache.exists()) throw IllegalStateException("lib download failed: ${e.message}")
            log("download failed - using cached copy")
        }
        return cache
    }

    private fun download(url: String, dst: File) {
        var current = url
        for (hop in 0 until 6) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 120000
            c.setRequestProperty("User-Agent", "BNMLoader")
            c.setRequestProperty("Accept", "application/octet-stream")
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location") ?: run {
                    c.disconnect()
                    throw IOException("redirect without Location header")
                }
                c.disconnect()
                current = next
                continue
            }
            if (code != 200) {
                c.disconnect()
                throw IOException("http $code")
            }
            c.inputStream.use { i -> dst.outputStream().use { i.copyTo(it) } }
            c.disconnect()
            return
        }
        throw IOException("too many redirects")
    }

    fun format_size(v: Long): String = when {
        v >= (1L shl 20) -> String.format(Locale.US, "%.1f MB", v / 1048576f)
        v >= (1L shl 10) -> String.format(Locale.US, "%.1f KB", v / 1024f)
        else -> "$v B"
    }
}
