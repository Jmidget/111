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

data class OtaProgressState(
    val isVisible: Boolean = false,
    val title: String = "Checking for updates...",
    val message: String = "",
    val progress: Float? = null,
    val isDoneOrError: Boolean = false
)

object OtaUpdater {
    // Make sure GITHUB_USER matches your exact GitHub username
    private const val GITHUB_USER = "Jmidget"
    private const val REPO_NAME = "111"

    fun cleanupOldApks(context: Context) {
        try {
            context.cacheDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".apk")) {
                    file.delete()
                }
            }
        } catch (_: Exception) {}
    }

    private fun parseBuildNumber(versionStr: String): Int {
        val parts = versionStr.trim().removePrefix("v").split(".")
        return parts.lastOrNull()?.toIntOrNull() ?: 0
    }

    suspend fun checkAndInstallUpdate(
        context: Context,
        onProgress: (OtaProgressState) -> Unit,
        onStatusText: (String) -> Unit
    ) {
        cleanupOldApks(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            onStatusText("Enable 'Allow from this source', then tap Check again")
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        val installedVersion = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
        val installedBuild = parseBuildNumber(installedVersion)

        onProgress(
            OtaProgressState(
                isVisible = true,
                title = "Checking for Updates",
                message = "Current version: v$installedVersion",
                progress = null
            )
        )
        val proto = "https" + ":" + "//"
        val releaseTagUrl = "${proto}github.com/Jmidget/111/releases/tag/latest"
        val directApkUrl = "${proto}github.com/Jmidget/111/releases/download/latest/app-debug.apk"

        val downloadResult = withContext(Dispatchers.IO) {
            try {
                val pageConn = (URL(releaseTagUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                val html = if (pageConn.responseCode == 200) {
                    pageConn.inputStream.bufferedReader().use { it.readText() }
                } else ""
                pageConn.disconnect()

                val match = Regex("""Latest Build \(1\.(\d+)\)""").find(html)
                val remoteBuild = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

                if (remoteBuild > 0 && remoteBuild <= installedBuild) {
                    return@withContext Result.failure<File>(
                        Exception("UP_TO_DATE:$installedVersion")
                    )
                }

                val targetLabel = if (remoteBuild > 0) "v1.$remoteBuild" else "latest update"
                withContext(Dispatchers.Main) {
                    onProgress(
                        OtaProgressState(
                            isVisible = true,
                            title = "Downloading $targetLabel",
                            message = "Connecting to GitHub...",
                            progress = 0f
                        )
                    )
                }

                var currentUrl = directApkUrl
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
                        Exception("Download failed (HTTP ${conn?.responseCode ?: 0})")
                    )
                }

                val totalBytes = conn.contentLengthLong
                val apkFile = File(context.cacheDir, "oto-update.apk")
                if (apkFile.exists()) apkFile.delete()

                conn.inputStream.use { input ->
                    apkFile.outputStream().use { output ->
                        val buffer = ByteArray(16384)
                        var downloaded = 0L
                        var lastUiUpdate = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate > 150L) {
                                lastUiUpdate = now
                                val pct = if (totalBytes > 0) (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
                                val mbDone = String.format("%.1f", downloaded / (1024f * 1024f))
                                val mbTotal = if (totalBytes > 0) String.format(" / %.1f MB", totalBytes / (1024f * 1024f)) else " MB"
                                withContext(Dispatchers.Main) {
                                    onProgress(
                                        OtaProgressState(
                                            isVisible = true,
                                            title = "Downloading $targetLabel",
                                            message = "$mbDone$mbTotal",
                                            progress = pct
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                val header = apkFile.inputStream().use { it.readNBytes(2) }
                val valid = apkFile.length() > 1_000_000L &&
                    header.size == 2 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte()

                if (!valid) {
                    apkFile.delete()
                    return@withContext Result.failure<File>(
                        Exception("Invalid APK file received from server")
                    )
                }

                Result.success(apkFile)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        downloadResult.onSuccess { apkFile ->
            try {
                onProgress(
                    OtaProgressState(
                        isVisible = true,
                        title = "Installing Update",
                        message = "Opening Android installer...",
                        progress = 1f,
                        isDoneOrError = true
                    )
                )
                onStatusText("Installing update...")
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
            } catch (e: Exception) {
                onStatusText("Install error: ${e.message}")
                onProgress(
                    OtaProgressState(
                        isVisible = true,
                        title = "Installer Error",
                        message = e.message ?: "Could not launch package installer",
                        progress = null,
                        isDoneOrError = true
                    )
                )
            }
        }.onFailure { err ->
            val msg = err.message ?: "Unknown error"
            if (msg.startsWith("UP_TO_DATE:")) {
                val ver = msg.removePrefix("UP_TO_DATE:")
                onStatusText("Up to date (v$ver)")
                onProgress(
                    OtaProgressState(
                        isVisible = true,
                        title = "You're Up to Date!",
                        message = "Oto Session Player v$ver is the latest version.",
                        progress = 1f,
                        isDoneOrError = true
                    )
                )
            } else {
                onStatusText("Update error: $msg")
                onProgress(
                    OtaProgressState(
                        isVisible = true,
                        title = "Update Failed",
                        message = msg,
                        progress = null,
                        isDoneOrError = true
                    )
                )
            }
        }
    }
}
