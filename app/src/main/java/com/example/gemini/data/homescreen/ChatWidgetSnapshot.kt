package com.example.gemini.data.homescreen

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.domain.model.Conversation
import com.example.gemini.ui.chat.ChatViewModel
import com.example.gemini.ui.homescreen.ActionsWidgetProvider
import com.example.gemini.ui.homescreen.ChatsWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One chat row persisted for the home-screen widget (read out-of-process). */
data class WidgetChat(
    val id: String,
    val agent: String,
    val title: String,
    val updatedAt: Long,
    val running: Boolean
) {
    val agentKind: AgentKind get() = AgentKind.entries.firstOrNull { it.name == agent } ?: AgentKind.AGY
}

/**
 * Small snapshot of recent chats for the home-screen widgets.
 * Written (debounced) when the chat list changes; widgets read it on update.
 */
object ChatWidgetSnapshot {
    private const val TAG = "ChatWidgetSnapshot"
    private const val MAX_CHATS = 20
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var started = false

    private fun file(context: Context): File =
        File(context.applicationContext.filesDir, "home_widgets/chats.json").also { it.parentFile?.mkdirs() }

    fun load(context: Context): List<WidgetChat> = runCatching {
        val f = file(context)
        if (!f.isFile) return emptyList()
        val arr = JSONArray(f.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            WidgetChat(
                id = o.optString("id"),
                agent = o.optString("agent", AgentKind.AGY.name),
                title = o.optString("title", "New Chat"),
                updatedAt = o.optLong("updatedAt", 0L),
                running = o.optBoolean("running", false)
            )
        }.filter { it.id.isNotBlank() }
    }.onFailure { Log.w(TAG, "load: ${it.message}") }.getOrDefault(emptyList())

    private fun write(context: Context, chats: List<WidgetChat>) {
        runCatching {
            val arr = JSONArray()
            chats.forEach { c ->
                arr.put(JSONObject().apply {
                    put("id", c.id)
                    put("agent", c.agent)
                    put("title", c.title)
                    put("updatedAt", c.updatedAt)
                    put("running", c.running)
                })
            }
            file(context).writeText(arr.toString())
        }.onFailure { Log.w(TAG, "write: ${it.message}") }
    }

    fun start(context: Context, vm: ChatViewModel) {
        synchronized(this) {
            if (started) return
            started = true
        }
        val app = context.applicationContext
        scope.launch {
            vm.conversations
                .distinctUntilChanged()
                .debounce(700)
                .collectLatest { list -> publish(app, list) }
        }
    }

    private fun publish(app: Context, list: List<Conversation>) {
        val chats = list
            .asSequence()
            .filter { it.parentConversationId == null && !it.archived }
            .sortedByDescending { it.updatedAt }
            .take(MAX_CHATS)
            .map { c ->
                WidgetChat(
                    id = c.id,
                    agent = c.agent.name,
                    title = c.title.ifBlank { "New Chat" },
                    updatedAt = c.updatedAt,
                    running = c.isRunning
                )
            }
            .toList()
        write(app, chats)
        notifyWidgets(app)
    }

    fun notifyWidgets(context: Context) {
        val app = context.applicationContext
        val mgr = AppWidgetManager.getInstance(app) ?: return
        fun ids(cls: Class<*>) = mgr.getAppWidgetIds(ComponentName(app, cls))
        val chats = ids(ChatsWidgetProvider::class.java)
        if (chats.isNotEmpty()) {
            app.sendBroadcast(Intent(app, ChatsWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, chats)
            })
        }
        val actions = ids(ActionsWidgetProvider::class.java)
        if (actions.isNotEmpty()) {
            app.sendBroadcast(Intent(app, ActionsWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, actions)
            })
        }
    }
}
