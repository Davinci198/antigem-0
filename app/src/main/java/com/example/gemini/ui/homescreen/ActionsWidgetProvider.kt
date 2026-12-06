package com.example.gemini.ui.homescreen

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.gemini.R
import com.example.gemini.data.homescreen.HomeLinks

/**
 * 4x1 Quick actions home-screen widget. Fixed actions (no config): New chat, Files, Run, Teams.
 * Taps open the app via [HomeLinks] targets.
 */
class ActionsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { updateOne(context, appWidgetManager, it) }
    }

    companion object {
        fun updateOne(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val rv = RemoteViews(context.packageName, R.layout.widget_actions)
            bind(context, rv, widgetId, R.id.widget_action_new_chat, 1, HomeLinks.Target.NewChat(null), "New chat")
            bind(context, rv, widgetId, R.id.widget_action_files, 2, HomeLinks.Target.OpenPage(HomeLinks.Page.FILES), "Files")
            bind(context, rv, widgetId, R.id.widget_action_run, 3, HomeLinks.Target.OpenPage(HomeLinks.Page.RUN), "Run")
            // TeamNeeds target exists in HomeLinks; MainActivity routing for Teams is not wired in this fork yet.
            bind(context, rv, widgetId, R.id.widget_action_teams, 4, HomeLinks.Target.TeamNeeds, "Teams")
            mgr.updateAppWidget(widgetId, rv)
        }

        private fun bind(
            context: Context,
            rv: RemoteViews,
            widgetId: Int,
            viewId: Int,
            slot: Int,
            target: HomeLinks.Target,
            label: String
        ) {
            rv.setTextViewText(viewId, label)
            val intent = HomeLinks.intent(context, target)
            val pi = PendingIntent.getActivity(
                context,
                widgetId * 10 + slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(viewId, pi)
        }
    }
}
