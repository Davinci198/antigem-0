package com.example.gemini.data.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.gemini.MainActivity
import com.example.gemini.R

/**
 * Tells the user that an agent finished while the app was in the background.
 *
 * Upstream's bridge has an attention feed for the same reason: an agent turn can take minutes, the
 * user leaves the app, and without this the answer sits unseen until they come back.
 */
object AgentNotifications {

    private const val CHANNEL = "agent_turns"
    private const val ID = 4211

    /**
     * Turns that finished while the app was in the background. The notification is the system-level
     * signal; this list is what the app says when the user comes back, so the answer is not missed
     * just because the notification was dismissed.
     */
    private val pending = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** Everything that finished while away, and clears it. */
    fun takePending(): List<String> = synchronized(pending) {
        val copy = pending.toList()
        pending.clear()
        copy
    }

    fun turnFinished(context: Context, agent: String, text: String) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Agent turns", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A chat agent finished or needs an answer"
                }
            )
        }
        val open = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = text.trim().replace(Regex("\\s+"), " ").take(160).ifBlank { "Turn finished" }
        val notification = NotificationCompat.Builder(appContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(agent)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        synchronized(pending) { pending += "$agent: $body" }
        AgentAttention.add(agent, body)
        runCatching { manager.notify(ID, notification) }
    }
}
