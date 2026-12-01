package com.jmidget.otosessionplayer

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object OtaUpdater {
    // Update this if you rename your GitHub username or repo
    private const val GITHUB_API_LATEST = "https://github.com"

    suspend fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            try {
                onStatus("Checking GitHub for updates...")
                val conn = URL(GITHUB_API_LATEST).openConnection() as HttpURLConnection
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                if (conn.responseCode != 200) {
                    onStatus("No published release found yet (HTTP ${conn.responseCode})")
                    return@withContext
                }

                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val releaseName = json.optString("name", "Latest Build")
                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name").endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                }

                if (apkUrl.isNullOrBlank()) {
                    onStatus("No APK asset attached to release")
                    return@withContext
                }

                onStatus("Downloading $releaseName...")
                val apkFile = File(context.cacheDir, "update.apk")
                URL(apkUrl).openStream().use { input ->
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
                onStatus("Update check failed: ${e.message}")
            }
        }
    }
}
