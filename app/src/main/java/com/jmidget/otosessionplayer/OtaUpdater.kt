package com.jmidget.otosessionplayer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

object OtaUpdater {
    // Make sure GITHUB_USER matches your exact GitHub username (from ://github.com)
    private const val GITHUB_USER = "Jmidget"
    private const val REPO_NAME = "111"

    fun checkAndInstallUpdate(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        try {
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

            val proto = "https" + ":" + "//"
            val releasePageUrl = "${proto}github.com/Jmidget/111/releases/tag/latest"
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(releasePageUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            onStatus("Opened latest release — tap app-debug.apk to Update")
        } catch (e: Exception) {
            onStatus("Could not open release: ${e.message}")
        }
    }
}
