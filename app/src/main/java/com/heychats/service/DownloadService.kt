package com.heychats.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.heychats.MainActivity
import com.heychats.R
import com.heychats.data.DownloadBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Keeps model downloads alive while the app is in the background and mirrors their progress into a
 * notification. The downloads themselves stay in the ViewModel; this service holds the process at
 * foreground priority so Android does not reclaim it mid-transfer, and gives the user a visible
 * progress bar plus a cancel action.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collector: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startInForeground(buildNotification(emptyMap()))
        collector?.cancel()
        collector = scope.launch {
            DownloadBus.active.collectLatest { downloads ->
                val manager = getSystemService(NotificationManager::class.java)
                // Failed transfers stay in DownloadBus so the Models screen can show the error and
                // a Retry button, but they must not keep an ongoing notification alive forever.
                val running = downloads.filterValues { it.error == null && !it.done }
                if (running.isEmpty()) {
                    manager?.cancel(NOTIFICATION_ID)
                    stopSelf()
                } else {
                    manager?.notify(NOTIFICATION_ID, buildNotification(running))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val running = DownloadBus.active.value.filterValues { it.error == null && !it.done }
        startInForeground(buildNotification(running))
        return START_STICKY
    }

    /** Declares the dataSync type so Android 14+ knows what the foreground service is for. */
    private fun startInForeground(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collector?.cancel()
        super.onDestroy()
    }

    private fun buildNotification(downloads: Map<String, com.heychats.data.DownloadProgress>): Notification {
        val values = downloads.values.toList()
        val totalBytes = values.sumOf { it.total }
        val doneBytes = values.sumOf { it.downloaded }
        val fraction = if (totalBytes > 0) (doneBytes.toDouble() / totalBytes).coerceIn(0.0, 1.0) else 0.0
        val speed = values.map { it.bytesPerSecond }.filter { it > 0 }.sum()
        val title = when (values.size) {
            0 -> "Preparing download…"
            1 -> values.first().label
            else -> "${values.size} downloads"
        }
        val text = buildString {
            if (totalBytes > 0) append("${(fraction * 100).roundToInt()}% · ")
            append("${doneBytes / (1024 * 1024)} / ${totalBytes / (1024 * 1024)} MB")
            if (speed > 0) append(" · ${String.format("%.1f", speed / (1024 * 1024))} MB/s")
        }

        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        if (totalBytes > 0) {
            builder.setProgress(1000, (fraction * 1000).toInt(), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        DownloadBus.onCancelAll?.let { cancel ->
            val cancelIntent = PendingIntent.getBroadcast(
                this, 1,
                Intent(this, CancelDownloadReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Cancel", cancelIntent)
        }

        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Model downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Progress for model and image pack downloads"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "heychats_downloads"
        private const val NOTIFICATION_ID = 4201

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            }
        }
    }
}
