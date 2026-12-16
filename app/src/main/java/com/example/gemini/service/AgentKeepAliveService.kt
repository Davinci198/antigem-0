package com.example.gemini.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.gemini.MainActivity
import com.example.gemini.R

/**
 * Keeps the process alive while an agent is answering.
 *
 * The agent runs inside the app process, so leaving the app let Android suspend it: the answer
 * died halfway and the notification that should have said "done" never came. A foreground
 * service does not survive an install — nothing of the app does — but it does survive the user
 * switching away, which is the common case.
 */
class AgentKeepAliveService : Service() {

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.agent_service_channel), NotificationManager.IMPORTANCE_LOW)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
        // Go foreground here, not only in onStartCommand: a service started with
        // startForegroundService must call this within a few seconds or the whole process is
        // killed with ForegroundServiceDidNotStartInTimeException. On a loaded phone the
        // start intent can sit in the main-thread queue longer than that (seen on 2026-12-11:
        // the app died with that exception while a Hermes turn was starting). Doing it in
        // onCreate removes the dependency on the intent being dispatched in time.
        runCatching { startForeground(NOTIFICATION_ID, notification()) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        // onCreate already did this; onStartCommand with an explicit action may follow a stop,
        // so re-assert it. Idempotent and cheap.
        runCatching { startForeground(NOTIFICATION_ID, notification()) }
        return START_STICKY
    }

    /**
     * A foreground-service notification carries NO_CLEAR, so if the service goes away without
     * taking it back the user is left with an "agent active" banner they cannot swipe until the
     * process dies. Seen on device on 2026-12-02: no service running, the notification still in
     * the shade. Both the destroy path and [stop] from the companion remove it explicitly.
     */
    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
        }
    }

    private fun notification(): android.app.Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, AgentKeepAliveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.agent_service_title))
            .setContentText(getString(R.string.agent_service_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, getString(R.string.agent_service_stop), stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "agent-keepalive"
        private const val NOTIFICATION_ID = 4241
        private const val ACTION_STOP = "com.example.gemini.STOP_AGENT"

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, AgentKeepAliveService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // Plain startService first: a service started this way carries no
                    // "startForeground within 5 s" obligation, and onStartCommand promotes it to
                    // foreground itself. startForegroundService is only the fallback for when the
                    // process is purely in the background and the platform refuses startService;
                    // that call is the one that can kill the process with
                    // ForegroundServiceDidNotStartInTimeException when the phone is overloaded.
                    try {
                        context.startService(intent)
                    } catch (_: IllegalStateException) {
                        ContextCompat.startForegroundService(context, intent)
                    }
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, AgentKeepAliveService::class.java)) }
            // The service may already be gone while its NO_CLEAR notification stayed behind, so
            // cancel it here too: stopping the turn must always clear the banner.
            runCatching {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.cancel(NOTIFICATION_ID)
            }
        }
    }
}
