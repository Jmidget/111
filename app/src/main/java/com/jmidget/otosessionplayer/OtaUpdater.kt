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
    // Replace "jmidget" below with your exact GitHub username if different
    private const val GITHUB_USER = "jmidget"
    private const val REPO_NAME = "111"

    suspend fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            try {
                onStatus("Connecting to GitHub Releases...")
                val directApkUrl = "https://github.com"

                val conn = (URL(directApkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "OtoSessionPlayer-Android")
                    connectTimeout = 15000
                    readTimeout = 30000
                }

                val code = conn.responseCode
                if (code != 200) {
                    onStatus("Release not found (HTTP $code) — verify GitHub username & public repo")
                    return@withContext
                }

                onStatus("Downloading latest APK...")
                val apkFile = File(context.cacheDir, "update.apk")
                conn.inputStream.use { input ->
                    apkFile.outputStream().use { output -> input.copyTo(output) }
                }

                onStatus("Launching installer...")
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
                onStatus("Update ready — tap Install on prompt")
            } catch (e: Exception) {
                onStatus("Update failed: ${e.message}")
            }
        }
    }
}
