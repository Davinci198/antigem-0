package com.example.gemini.data.orch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.gemini.R
import java.util.concurrent.TimeUnit

/**
 * Tells the user when a task reaches `review`, through the same notification channel the app already
 * uses for its foreground work.
 *
 * The plan's rule for this feature is "reuse the existing channel, do not invent a second port or a
 * second notification path". So: no server, no socket, no polling loop of our own. The board is the
 * state (it is re-read from the task records every time), and this notifier only remembers which
 * task ids it has already announced, so a task that stays in review does not buzz twice.
 */
object OrchReviewNotifier {
    private const val PREFS = "orch_review_prefs"
    private const val KEY_NOTIFIED = "notified_ids"
    private const val CHANNEL_ID = "orch_reviews"
    private const val NOTIFICATION_ID_BASE = 7400

    /** Posts one notification per task that entered `review` since the last look. */
    fun notifyNew(context: Context, tasks: List<OrchTaskRow>) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getStringSet(KEY_NOTIFIED, emptySet())?.toMutableSet() ?: mutableSetOf()

        val inReview = tasks.filter { it.state == "review" }
        // A task that left review (merged, failed, archived) may be announced again if it comes back.
        seen.retainAll(inReview.map { it.id }.toSet())

        val fresh = inReview.filter { it.id !in seen }
        if (fresh.isEmpty()) {
            prefs.edit().putStringSet(KEY_NOTIFIED, seen).apply()
            return
        }
        ensureChannel(context)
        fresh.take(5).forEachIndexed { index, task ->
            manager.notify(NOTIFICATION_ID_BASE + index, notification(context, task))
            seen.add(task.id)
        }
        prefs.edit().putStringSet(KEY_NOTIFIED, seen).apply()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.orch_review_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.orch_review_channel_desc)
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun notification(context: Context, task: OrchTaskRow) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(context.getString(R.string.orch_review_title))
            .setContentText(context.getString(R.string.orch_review_text, task.shortId, task.goal))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.orch_review_text, task.shortId, task.goal))
            )
            .setAutoCancel(true)
            .setContentIntent(openTasks(context))
            .build()

    private fun openTasks(context: Context): PendingIntent {
        // The board itself, not the last screen: a notification that says a task waits for a verdict
        // must land on that task, and MainActivity would drop the user back into whatever chat was open.
        val intent = Intent(context, com.example.gemini.ui.orch.OrchTasksActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/**
 * Reads the board every 15 minutes and hands it to [OrchReviewNotifier].
 *
 * WorkManager's floor is 15 minutes, which is the right order of magnitude for "a task is waiting for
 * your verdict": it is not an alarm, and a review that waits another quarter of an hour costs nothing.
 * The bridge route calls the notifier directly too, so a phone that is being used sees it at once.
 */
class OrchReviewWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val board = when (val result = OrchTaskRepository.board(applicationContext)) {
            is OrchResult.Ok -> result.value
            // Not installed / not published yet is not a failure worth retrying loudly; the next run
            // will see the same board and say nothing.
            is OrchResult.Unavailable -> return Result.success()
            is OrchResult.Refused -> return Result.success()
        }
        OrchReviewNotifier.notifyNew(applicationContext, board.tasks)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "orch_review_watch"

        /** Idempotent: ExistingPeriodicWorkPolicy.KEEP keeps one schedule per install. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<OrchReviewWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
