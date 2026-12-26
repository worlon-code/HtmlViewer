package com.worlon.htmlviewer.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class Release(val version: String, val apkUrl: String, val size: Long, val sha256: String?)

/** Looks for new versions among the app's releases on GitHub. */
class Updates(context: Context) {

    private val context = context.applicationContext

    val currentVersion: String =
        this.context.packageManager.getPackageInfo(this.context.packageName, 0).versionName ?: "?"

    /** The newest release when it is newer than this app, or null. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val connection = connect(LATEST)
        val answer = try {
            if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return@withContext null
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("GitHub answered ${connection.responseCode}")
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
        val version = answer.getString("tag_name").removePrefix("v")
        if (!Version.isNewer(version, currentVersion)) return@withContext null
        val assets = answer.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk", ignoreCase = true) }
            ?: return@withContext null
        Release(
            version = version,
            apkUrl = apk.getString("browser_download_url"),
            size = apk.getLong("size"),
            sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        )
    }

    /** Downloads the release and checks that it arrived whole. */
    suspend fun download(release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "updates")
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, "HtmlViewer-${FileNames.clean(release.version)}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = connect(release.apkUrl)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("GitHub answered ${connection.responseCode}")
            var done = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        done += count
                        if (release.size > 0) onProgress((done.toFloat() / release.size).coerceAtMost(1f))
                    }
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            if (done != release.size || (release.sha256 != null && release.sha256 != sha256)) {
                throw IOException("The download is damaged")
            }
            file
        } catch (e: Throwable) {
            file.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "HtmlViewer")
    }

    private companion object {
        const val LATEST = "https://api.github.com/repos/worlon-code/HtmlViewer/releases/latest"
    }
}
