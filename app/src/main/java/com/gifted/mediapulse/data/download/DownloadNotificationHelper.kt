package com.gifted.mediapulse.data.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gifted.mediapulse.MainActivity
import com.gifted.mediapulse.PulseWaveApp
import com.gifted.mediapulse.R

class DownloadCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val trackId = intent.getStringExtra(EXTRA_DOWNLOAD_ID) ?: return
        val app = context.applicationContext as? PulseWaveApp ?: return
        app.container.downloadManager.cancelDownload(trackId)
        app.container.tikTokMediaDownloader.cancelJob(trackId)
        NotificationManagerCompat.from(context).cancel(trackId.hashCode())
    }

    companion object {
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
    }
}

class DownloadNotificationHelper(private val context: Context) {

    private val notificationManager: NotificationManagerCompat =
        NotificationManagerCompat.from(context)

    init {
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.download_channel_description)
                setShowBadge(false)
            }
            val sysManager = context.getSystemService(NotificationManager::class.java)
            sysManager?.createNotificationChannel(channel)
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showProgress(
        downloadId: String,
        title: String,
        statusText: String,
        progressPercent: Int?,
    ) {
        if (!canPostNotifications()) return

        val cancelIntent = Intent(context, DownloadCancelReceiver::class.java).apply {
            putExtra(DownloadCancelReceiver.EXTRA_DOWNLOAD_ID, downloadId)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            downloadId.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setColor(0xFF2EE6A6.toInt())
            .setSubText("MediaPulse")
            .setContentTitle(title)
            .setContentText(statusText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(0, context.getString(R.string.cancel_download), cancelPendingIntent)

        if (progressPercent != null) {
            builder.setProgress(100, progressPercent.coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        runCatching {
            notificationManager.notify(notificationIdFor(downloadId), builder.build())
        }
    }

    fun showCompleted(downloadId: String, title: String, message: String) {
        if (!canPostNotifications()) return
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setColor(0xFF2EE6A6.toInt())
            .setSubText("Saved")
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openAppIntent)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setProgress(0, 0, false)
            .build()

        runCatching {
            notificationManager.notify(notificationIdFor(downloadId), notification)
        }
    }

    fun showFailed(downloadId: String, title: String, reason: String) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setColor(0xFFFF6B6B.toInt())
            .setSubText("Transfer Alert")
            .setContentTitle("Download failed: $title")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setAutoCancel(true)
            .setOngoing(false)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setProgress(0, 0, false)
            .build()

        runCatching {
            notificationManager.notify(notificationIdFor(downloadId), notification)
        }
    }

    fun cancelNotification(downloadId: String) {
        runCatching {
            notificationManager.cancel(notificationIdFor(downloadId))
        }
    }

    private fun notificationIdFor(downloadId: String): Int {
        // Keep positive non-colliding IDs away from Media3's 1001 playback ID
        return (downloadId.hashCode() and 0x0FFFFFFF) + 2000
    }

    companion object {
        const val CHANNEL_ID = "mediapulse_downloads"
    }
}
