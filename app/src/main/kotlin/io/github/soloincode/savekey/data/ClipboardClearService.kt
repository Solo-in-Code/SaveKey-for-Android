// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import io.github.soloincode.savekey.R

/**
 * Keeps SaveKey running for the [SecureClipboard.timeoutSeconds] after a secret is copied, then
 * clears the clipboard. Android 14 pauses apps in the background (and Samsung phones delay
 * background jobs), so a timer that is not part of a running service may not fire in time.
 * On Android 14+ this is a "short service", the kind Android provides for short tasks like this.
 * Its notification shows the countdown and offers "Clear now".
 */
class ClipboardClearService : Service() {
    // Settings → Language on Android 12 and older.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLEAR_NOW) {
            finish("Clear now (notification)")
            return START_NOT_STICKY
        }
        val seconds = intent?.getIntExtra(EXTRA_SECONDS, SecureClipboard.timeoutSeconds) ?: SecureClipboard.timeoutSeconds
        try {
            val notification = notification(seconds)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            ClipboardLog.add(this, "Countdown started (foreground service)")
        } catch (e: Exception) {
            ClipboardLog.add(this, "Countdown service NOT allowed: ${e.javaClass.simpleName}")
            // Not allowed to run in the foreground: stop (a started service that never reaches
            // the foreground would crash the app). The WorkManager job and the check when SaveKey
            // comes back to the front still clear the clipboard.
            stopSelf()
            return START_NOT_STICKY
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ finish("countdown ended (foreground service)") }, seconds * 1000L)
        return START_NOT_STICKY
    }

    /** Android 14+ ends a short service after about 3 minutes; clear before that happens. */
    override fun onTimeout(startId: Int) {
        finish("service time limit")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun finish(reason: String) {
        handler.removeCallbacksAndMessages(null)
        SecureClipboard.clear(applicationContext, reason)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(seconds: Int): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.clipboard_channel), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
        }
        val clearNow = PendingIntent.getService(
            this, 1,
            Intent(this, ClipboardClearService::class.java).setAction(ACTION_CLEAR_NOW),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ms_content_copy)
            .setContentTitle(getString(R.string.clipboard_notification_title))
            .setContentText(getString(R.string.clipboard_notification_text))
            .setWhen(System.currentTimeMillis() + seconds * 1000L)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, getString(R.string.clear_now), clearNow).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "clipboard"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_CLEAR_NOW = "io.github.soloincode.savekey.CLEAR_CLIPBOARD"
        private const val EXTRA_SECONDS = "seconds"

        /** Starts the countdown. Called right after copying, while SaveKey is on screen. */
        fun start(context: Context, seconds: Int) {
            val intent = Intent(context, ClipboardClearService::class.java).putExtra(EXTRA_SECONDS, seconds)
            try {
                context.startForegroundService(intent)
            } catch (e: Exception) {
                // Falls back to the WorkManager job.
                ClipboardLog.add(context, "Countdown service could not start: ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ClipboardClearService::class.java))
        }
    }
}
