package com.example.gemini.ui.homescreen

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.gemini.R
import com.example.gemini.data.homescreen.ChatWidgetSnapshot
import com.example.gemini.data.homescreen.HomeLinks
import com.example.gemini.domain.model.AgentKind

/**
 * 4x3 Chats home-screen widget. Shows recent chats from a small persisted snapshot
 * (written by [ChatWidgetSnapshot] when chats change). Taps open the chat in the app.
 */
class ChatsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { updateOne(context, appWidgetManager, it) }
    }

    companion object {
        private val ROW_IDS = intArrayOf(
            R.id.widget_chat_row_1,
            R.id.widget_chat_row_2,
            R.id.widget_chat_row_3,
            R.id.widget_chat_row_4,
            R.id.widget_chat_row_5
        )
        private val TITLE_IDS = intArrayOf(
            R.id.widget_chat_title_1,
            R.id.widget_chat_title_2,
            R.id.widget_chat_title_3,
            R.id.widget_chat_title_4,
            R.id.widget_chat_title_5
        )
        private val SUB_IDS = intArrayOf(
            R.id.widget_chat_sub_1,
            R.id.widget_chat_sub_2,
            R.id.widget_chat_sub_3,
            R.id.widget_chat_sub_4,
            R.id.widget_chat_sub_5
        )

        fun updateOne(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val rv = RemoteViews(context.packageName, R.layout.widget_chats)
            val chats = ChatWidgetSnapshot.load(context).take(ROW_IDS.size)

            val headerIntent = pendingForTarget(context, widgetId * 100 + 1, HomeLinks.Target.OpenPage(HomeLinks.Page.CHAT))
            rv.setOnClickPendingIntent(R.id.widget_chats_header, headerIntent)
            val newIntent = pendingForTarget(context, widgetId * 100 + 2, HomeLinks.Target.NewChat(null))
            rv.setOnClickPendingIntent(R.id.widget_chats_new, newIntent)

            rv.setViewVisibility(R.id.widget_chats_empty, if (chats.isEmpty()) View.VISIBLE else View.GONE)

            for (i in ROW_IDS.indices) {
                val chat = chats.getOrNull(i)
                if (chat == null) {
                    rv.setViewVisibility(ROW_IDS[i], View.GONE)
                } else {
                    rv.setViewVisibility(ROW_IDS[i], View.VISIBLE)
                    rv.setTextViewText(TITLE_IDS[i], chat.title.ifBlank { "New Chat" })
                    val sub = buildString {
                        append(agentLabel(chat.agentKind))
                        if (chat.running) append(" · working")
                    }
                    rv.setTextViewText(SUB_IDS[i], sub)
                    val pi = pendingForTarget(
                        context,
                        widgetId * 100 + 10 + i,
                        HomeLinks.Target.Chat(chat.agentKind, chat.id)
                    )
                    rv.setOnClickPendingIntent(ROW_IDS[i], pi)
                }
            }
            mgr.updateAppWidget(widgetId, rv)
        }

        private fun agentLabel(agent: AgentKind): String = when (agent) {
            AgentKind.AGY -> "Antigravity"
            AgentKind.CLAUDE -> "Claude"
            AgentKind.OPENCODE -> "OpenCode"
            AgentKind.DEEPSEEK_HARNESS -> "DeepSeek"
            AgentKind.HERMES -> "Hermes"
        }

        private fun pendingForTarget(context: Context, requestCode: Int, target: HomeLinks.Target): PendingIntent {
            val intent = HomeLinks.intent(context, target)
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
