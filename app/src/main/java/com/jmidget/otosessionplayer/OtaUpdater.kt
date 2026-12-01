package com.jmidget.otosessionplayer

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object OtaUpdater {
    // Make sure GITHUB_USER matches your exact GitHub username
    private const val GITHUB_USER = "Jmidget"
    private const val REPO_NAME = "111"

    suspend fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            try {
                onStatus("Connecting to GitHub Releases...")
                var currentUrl = "https://github.com"
                var conn: HttpURLConnection? = null
                var redirects = 0

                while (redirects < 6) {
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                        connectTimeout = 15000
                        readTimeout = 30000
                    }
                    val code = c.responseCode
                    if (code in 300..399) {
                        val nextLoc = c.getHeaderField("Location") ?: break
                        currentUrl = URL(URL(currentUrl), nextLoc).toString()
                        c.disconnect()
                        redirects++
                    } else {
                        conn = c
                        break
                    }
                }

                if (conn == null || conn.responseCode != 200) {
                    onStatus("Download failed (HTTP ${conn?.responseCode ?: 0}) — check repo visibility")
                    return@withContext
                }

                onStatus("Downloading APK...")
                val apkFile = File(context.cacheDir, "update.apk")
                if (apkFile.exists()) apkFile.delete()

                conn.inputStream.use { input ->
                    apkFile.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()

                // Verify the downloaded file is a valid ZIP/APK ("PK" header) and > 1 MB
                val header = apkFile.inputStream().use { it.readNBytes(2) }
                val isValidApk = apkFile.length() > 1_000_000L &&
                    header.size == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()

                if (!isValidApk) {
                    onStatus("Invalid APK downloaded (${apkFile.length() / 1024} KB) — check GitHub username")
                    return@withContext
                }

                onStatus("Launching installer (${apkFile.length() / (1024 * 1024)} MB)...")
                val contentUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
                onStatus("Tap Update on the Android prompt")
            } catch (e: Exception) {
                onStatus("Update error: ${e.message}")
            }
        }
    }
}
