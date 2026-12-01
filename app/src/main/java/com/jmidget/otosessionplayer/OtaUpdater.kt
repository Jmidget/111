package com.jmidget.otosessionplayer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object OtaUpdater {
    // Make sure GITHUB_USER matches your exact GitHub username
    private const val GITHUB_USER = "jmidget"
    private const val REPO_NAME = "111"

    suspend fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        // 1. Verify Android "Install unknown apps" permission is enabled for this app
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            onStatus("Enable 'Allow from this source', then tap Check again")
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        val result = withContext(Dispatchers.IO) {
            try {
                withContext(Dispatchers.Main) { onStatus("Connecting to GitHub Releases...") }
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
                    return@withContext Result.failure<File>(
                        Exception("HTTP ${conn?.responseCode ?: 0} — check GitHub username/repo")
                    )
                }

                withContext(Dispatchers.Main) { onStatus("Downloading latest APK...") }
                val apkFile = File(context.cacheDir, "update.apk")
                if (apkFile.exists()) apkFile.delete()

                conn.inputStream.use { input ->
                    apkFile.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()

                val header = apkFile.inputStream().use { it.readNBytes(2) }
                val isValidApk = apkFile.length() > 1_000_000L &&
                    header.size == 2 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte()

                if (!isValidApk) {
                    return@withContext Result.failure<File>(
                        Exception("Invalid file (${apkFile.length() / 1024} KB) — check repo visibility")
                    )
                }

                Result.success(apkFile)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        result.onSuccess { apkFile ->
            try {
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
                onStatus("Installer launch failed: ${e.message}")
            }
        }.onFailure { err ->
            onStatus("Update error: ${err.message}")
        }
    }
}
