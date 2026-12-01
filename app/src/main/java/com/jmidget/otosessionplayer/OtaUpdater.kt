package com.jmidget.otosessionplayer

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

object OtaUpdater {
    // Replace "jmidget" below with your exact GitHub username if different
    private const val GITHUB_USER = "Jmidget"
    private const val REPO_NAME = "111"

    fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        try {
            // 1. Check "Install unknown apps" permission on Android 8+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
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

            // 2. Use Android System DownloadManager (handles redirects, HTTPS, & installer notification)
            val apkUrl = "https://github.com"
            val fileName = "OtoSessionPlayer-update-${System.currentTimeMillis()}.apk"

            val request = DownloadManager.Request(Uri.parse(apkUrl)).apply {
                setTitle("Oto Session Player Update")
                setDescription("Downloading latest release from GitHub...")
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            onStatus("Downloading in notification bar — tap notification when done to Update!")
        } catch (e: Exception) {
            onStatus("Could not start download: ${e.message}")
        }
    }
}
