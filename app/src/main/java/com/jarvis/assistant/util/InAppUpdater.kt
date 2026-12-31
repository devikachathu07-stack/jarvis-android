package com.jarvis.assistant.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * Seamless In-App OTA APK downloader and installer using Android DownloadManager + FileProvider.
 */
object InAppUpdater {

    private var activeDownloadId: Long = -1L

    fun downloadAndInstall(context: Context, apkUrl: String, fileName: String) {
        val cleanName = fileName.ifBlank { "Jarvis-update.apk" }
        try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val destFile = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), cleanName)
            if (destFile.exists()) destFile.delete()

            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("Jarvis Update ($cleanName)")
                .setDescription("Downloading latest Jarvis APK from GitHub Releases...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationUri(Uri.fromFile(destFile))
                .setMimeType("application/vnd.android.package-archive")

            activeDownloadId = dm.enqueue(request)
            Toast.makeText(context, "Downloading $cleanName...", Toast.LENGTH_SHORT).show()

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent?) {
                    val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                    if (id == activeDownloadId) {
                        try {
                            context.applicationContext.unregisterReceiver(this)
                        } catch (_: Exception) {
                        }
                        installApk(context, destFile)
                    }
                }
            }

            ContextCompat.registerReceiver(
                context.applicationContext,
                receiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (e: Exception) {
            // Fallback cleanly to browser if DownloadManager fails
            Toast.makeText(context, "Opening download in browser...", Toast.LENGTH_SHORT).show()
            DeviceControlHelper.safeStartActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
        }
    }

    private fun installApk(context: Context, file: File) {
        if (!file.exists()) {
            Toast.makeText(context, "Downloaded APK not found.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Toast.makeText(context, "Install failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
