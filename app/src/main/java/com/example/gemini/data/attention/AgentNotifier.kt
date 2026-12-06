package com.example.gemini.data.attention

import com.example.gemini.R
import com.example.gemini.data.attention.AttentionHub.ChatState
import com.example.gemini.data.attention.AttentionHub.Item
import com.example.gemini.data.homescreen.HomeLinks
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.chat.ChatViewModel
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Ported from upstream ai.antigem.data.attention.AgentNotifier.
 *
 * Tells the user when a chat needs them or has finished, from [AttentionHub]:
 * app in front + that chat on screen: nothing; app in front + another chat: in-app banner;
 * background/screen off: one notification per chat, updated in place, removed once answered anywhere.
 *
 * Fork adaptations (vs upstream):
 * - All L.* strings replaced with plain English literals (fork has no attention i18n table).
 * - agentLabel(): local when() over fork AgentKind (no HomeIcons in fork; DSH label kept for DEEPSEEK_HARNESS).
 * - eligible(): upstream excluded Jarvis chats/tasks/managers and HiddenChats-quiet team chats. Fork has neither
 *   Jarvis stack nor HiddenChats, so both checks are dropped (TODO: re-add the HiddenChats quiet check when the
 *   Teams data port lands, else team member chats will notify twice — once here, once via TeamNotifier).
 * - titleOf(): upstream read vm.allConversations (absent in fork); falls back to the current conversation's title
 *   when it matches, else the chat id.
 * - isRisky(): upstream used JarvisController.bashRisk (absent); always false, so Approve shows on all API levels.
 * - Public API Teams needs is unchanged: teamPet(), setTeamWaiting(), showReplyResult(), banner/workingLine flows.
 */
object AgentNotifier {
    private const val CH_NEEDS = "agent_needs_you"
    private const val CH_DONE = "agent_finished"
    private const val NOTIF_ID = 7802
    private const val TAG_NEEDS = "needs:"
    private const val TAG_DONE = "done:"

    private lateinit var app: Application
    private var vm: ChatViewModel? = null
    private var prefs: SharedPreferences? = null
    private var started = false
    private var startedAt = 0L

    private val _on = MutableStateFlow(true)
    /** The whole system: off = no notification, no banner, no "Working" line. */
    val notificationsOn: StateFlow<Boolean> = _on.asStateFlow()

    fun setNotificationsOn(on: Boolean) {
        _on.value = on
        prefs?.edit()?.putBoolean("notifications_on", on)?.apply()
        AttentionHub.scope.launch {
            if (!on) {
                AttentionHub.chats.value.keys.forEach { cancelFor(it) }
                dismissBanner()
            }
            updateWorkingLine(AttentionHub.chats.value)
        }
    }

    // each kind of alert, while the system is on
    private val needsOn get() = _on.value && _needsYou.value
    private val doneOn get() = _on.value && _finished.value
    private val bannerOn get() = _on.value && _bannerOn.value

    private val _needsYou = MutableStateFlow(true)
    /** Notify when a chat waits for an approval or an answer. */
    val notifyNeedsYou: StateFlow<Boolean> = _needsYou.asStateFlow()

    private val _finished = MutableStateFlow(true)
    /** Notify when a chat finishes (or stops with an error). */
    val notifyFinished: StateFlow<Boolean> = _finished.asStateFlow()

    private val _bannerOn = MutableStateFlow(true)
    /** While the app is in front: a banner for other chats. */
    val inAppBanner: StateFlow<Boolean> = _bannerOn.asStateFlow()

    fun setNotifyNeedsYou(on: Boolean) {
        _needsYou.value = on
        prefs?.edit()?.putBoolean("notify_needs_you", on)?.apply()
        if (!on) AttentionHub.scope.launch { AttentionHub.chats.value.keys.forEach { cancel(TAG_NEEDS + it) } }
    }

    fun setNotifyFinished(on: Boolean) {
        _finished.value = on
        prefs?.edit()?.putBoolean("notify_finished", on)?.apply()
        if (!on) AttentionHub.scope.launch { AttentionHub.chats.value.keys.forEach { cancel(TAG_DONE + it) } }
    }

    private val _vibrateNeeds = MutableStateFlow(true)
    /** A short double buzz when a chat starts waiting for an approval or an answer. */
    val vibrateNeedsYou: StateFlow<Boolean> = _vibrateNeeds.asStateFlow()

    fun setVibrateNeedsYou(on: Boolean) {
        _vibrateNeeds.value = on
        prefs?.edit()?.putBoolean("vibrate_needs_you", on)?.apply()
    }

    fun setInAppBanner(on: Boolean) {
        _bannerOn.value = on
        prefs?.edit()?.putBoolean("in_app_banner", on)?.apply()
        if (!on) dismissBanner()
    }

    enum class BannerKind { NEEDS, DONE, FAILED }

    data class Banner(
        val chatId: String,
        val agent: AgentKind,
        val title: String,
        val kind: BannerKind,
        val text: String,
        val item: Item?,
        /** Approve / Deny or the question's options can be shown on the banner. */
        val canAnswer: Boolean,
        val key: Long
    )

    private val _banner = MutableStateFlow<Banner?>(null)
    val banner: StateFlow<Banner?> = _banner.asStateFlow()

    fun dismissBanner() {
        _banner.value = null
    }

    /** Dismisses the banner only if it is still the one with [key] (a swipe must not remove a newer banner). */
    fun dismissBanner(key: Long) {
        _banner.value?.takeIf { it.key == key }?.let { _banner.compareAndSet(it, null) }
    }

    private val _workingLine = MutableStateFlow<String?>(null)
    /** "Working: <chat>" / "2 chats working" for the app's ongoing notification; null when no chat works. */
    val workingLine: StateFlow<String?> = _workingLine.asStateFlow()

    // ------------------------------------------------------------------ for the pets

    enum class PetCue { NEEDS_YOU, DONE, FAILED }

    /** Something a pet reacts to: a chat (not the one on screen) needs the user, finished or failed. */
    data class PetEvent(val cue: PetCue, val chatTitle: String)

    private val _petEvents = MutableSharedFlow<PetEvent>(extraBufferCapacity = 4)
    val petEvents: SharedFlow<PetEvent> = _petEvents.asSharedFlow()

    private val _waitingChats = MutableStateFlow(0)
    /** How many chats wait for the user: the pets' badge. Teams' Needs-you items count too. */
    val waitingChats: StateFlow<Int> = _waitingChats.asStateFlow()
    @Volatile private var genericWaiting = 0
    @Volatile private var teamWaiting = 0

    /** Teams: its Needs-you count joins the pet's badge. */
    fun setTeamWaiting(n: Int) {
        teamWaiting = n
        _waitingChats.value = genericWaiting + teamWaiting
    }

    /** Teams' news for the pet (a reply or result for the user while the app is open, something that needs the user). */
    fun teamPet(cue: PetCue, line: String) {
        _petEvents.tryEmit(PetEvent(cue, line))
    }

    /**
     * The chat a double-tap on the pet opens: the one waiting for the user the longest, else the one working that
     * started last; null: none (open the app on the chat it shows).
     */
    fun bestChatToOpen(): Pair<String, AgentKind>? {
        if (!started) return null
        val chats = AttentionHub.chats.value.values.filter { eligible(it) }
        val best = chats.filter { it.isWaiting }.minByOrNull { c -> c.waiting.minOf { it.since } }
            ?: chats.filter { it.state == AttentionHub.WORKING }.maxByOrNull { it.started }
        return best?.let { it.id to it.agent }
    }

    /** A chat in the pet's glance, with the title the chat list shows. */
    data class GlanceChat(val chat: ChatState, val title: String)

    /**
     * The chats the pet's glance shows: waiting for the user (longest first), working (newest first), then finished
     * in the last half hour (newest first); at most [max].
     */
    fun glanceChats(now: Map<String, ChatState>, max: Int = 6): List<GlanceChat> {
        if (!started) return emptyList()
        val recent = System.currentTimeMillis() - 30 * 60_000L
        fun rank(c: ChatState) = when {
            c.isWaiting -> 0
            c.state == AttentionHub.WORKING -> 1
            else -> 2
        }
        return now.values
            .filter { c -> c.isWaiting || c.state == AttentionHub.WORKING || ((c.state == AttentionHub.DONE || c.state == AttentionHub.FAILED) && c.ended >= recent) }
            .filter { eligible(it) }
            .sortedWith(compareBy<ChatState>({ rank(it) }, { c ->
                when (rank(c)) {
                    0 -> c.waiting.minOf { it.since }
                    1 -> -c.started
                    else -> -c.ended
                }
            }))
            .take(max)
            .mapNotNull { c -> titleOf(c)?.let { GlanceChat(c, it) } }
    }

    private fun petCue(c: ChatState, cue: PetCue, visible: Boolean, open: String?) {
        if (visible && c.id == open) return
        val title = titleOf(c) ?: return
        _petEvents.tryEmit(PetEvent(cue, title))
    }

    // only touched on AttentionHub's thread
    private var prev: Map<String, ChatState> = emptyMap()
    private val announced = HashSet<String>()
    private val endSeen = HashMap<String, Long>()
    private var bannerKey = 0L

    @Synchronized
    fun start(application: Application, viewModel: ChatViewModel) {
        if (started) return
        started = true
        app = application
        vm = viewModel
        startedAt = System.currentTimeMillis()
        prefs = application.getSharedPreferences("chat_alerts", Context.MODE_PRIVATE).also { p ->
            _on.value = p.getBoolean("notifications_on", true)
            _needsYou.value = p.getBoolean("notify_needs_you", true)
            _finished.value = p.getBoolean("notify_finished", true)
            _bannerOn.value = p.getBoolean("in_app_banner", true)
            _vibrateNeeds.value = p.getBoolean("vibrate_needs_you", true)
        }
        // Create the channels now, from the foreground activity: a channel first created by a background
        // broadcast never shows Android 13's permission prompt (targetSdk 28), so its post is dropped silently.
        ensureChannels()
        AttentionHub.scope.launch { AttentionHub.chats.collect { onChats(it) } }
        AttentionHub.scope.launch {
            combine(viewModel.currentConversation, AttentionHub.appVisible) { c, visible -> c?.id to visible }
                .distinctUntilChanged()
                .collect { (open, visible) -> onScreen(open, visible) }
        }
    }

    // ------------------------------------------------------------------ deciding

    private fun onChats(now: Map<String, ChatState>) {
        val visible = AttentionHub.appVisible.value
        val open = vm?.currentConversation?.value?.id
        for (c in now.values) {
            val before = prev[c.id]
            if (c.waiting != before?.waiting) onWaitingChanged(c, visible, open)
            if ((c.state == AttentionHub.DONE || c.state == AttentionHub.FAILED) && c.ended >= startedAt && endSeen[c.id] != c.ended) {
                endSeen[c.id] = c.ended
                onEnded(c, visible, open)
            }
        }
        val live = HashSet<String>()
        now.values.forEach { c -> c.waiting.forEach { live += key(c.id, it.id) } }
        announced.retainAll(live)
        endSeen.keys.retainAll(now.keys)
        prev = now
        updateWorkingLine(now)
        genericWaiting = now.values.count { it.isWaiting && eligible(it) }
        _waitingChats.value = genericWaiting + teamWaiting
    }

    private fun key(chat: String, item: String) = chat + "\u0000" + item

    private fun onWaitingChanged(c: ChatState, visible: Boolean, open: String?) {
        val fresh = c.waiting.filter { announced.add(key(c.id, it.id)) }
        val b = _banner.value
        if (b != null && b.chatId == c.id && b.kind == BannerKind.NEEDS && c.waiting.none { it.id == b.item?.id }) {
            // its request was answered: the chat's next one, or nothing
            if (c.waiting.isEmpty()) dismissBanner() else showBanner(c, BannerKind.NEEDS, c.waiting.first())
        }
        if (c.waiting.isEmpty()) {
            cancel(TAG_NEEDS + c.id)
            return
        }
        if (!eligible(c)) return
        if (fresh.isNotEmpty() && fresh.first().since >= startedAt) {
            petCue(c, PetCue.NEEDS_YOU, visible, open)
            // on any screen, even this chat's: the user may be reading something else while it waits
            if (_on.value && _vibrateNeeds.value) buzzNeeds()
        }
        if (fresh.isEmpty()) {
            // one of several was answered: the notification shows the next, quietly
            if (!visible && needsOn) postNeeds(c, alert = false)
            return
        }
        when {
            visible && c.id == open -> Unit
            // a request that waited from before the app started is in the chat list already: no banner for it
            visible -> if (bannerOn && fresh.first().since >= startedAt) showBanner(c, BannerKind.NEEDS, fresh.first())
            needsOn -> postNeeds(c, alert = true)
        }
    }

    /** Two short pulses, so it does not feel like a single "chat finished" buzz. */
    @Suppress("DEPRECATION")
    private fun buzzNeeds() {
        runCatching {
            val v = app.getSystemService(Vibrator::class.java) ?: return
            val pattern = longArrayOf(0, 40, 90, 40)
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1)) else v.vibrate(pattern, -1)
        }
    }

    private fun onEnded(c: ChatState, visible: Boolean, open: String?) {
        cancel(TAG_NEEDS + c.id)
        if (!eligible(c)) return
        val failed = c.state == AttentionHub.FAILED
        petCue(c, if (failed) PetCue.FAILED else PetCue.DONE, visible, open)
        when {
            visible && c.id == open -> Unit
            visible -> if (bannerOn) showBanner(c, if (failed) BannerKind.FAILED else BannerKind.DONE, null)
            doneOn -> postDone(c)
        }
    }

    private fun onScreen(open: String?, visible: Boolean) {
        if (visible && open != null) {
            // the user is in the chat now: its notifications and banner are done with
            cancel(TAG_NEEDS + open)
            cancel(TAG_DONE + open)
            if (_banner.value?.chatId == open) dismissBanner()
        }
        if (!visible) {
            dismissBanner()
            // what still waits goes to the notification shade, quietly (it was on a banner or on screen)
            if (needsOn) {
                for (c in AttentionHub.chats.value.values) if (c.isWaiting && eligible(c)) postNeeds(c, alert = false)
            }
        }
    }

    /**
     * Fork: upstream also excluded Jarvis chats/tasks/managers and HiddenChats-quiet team chats; fork has neither
     * stack, so only the title check remains. TODO(teams-port): re-add the quiet check when Teams data lands.
     */
    private fun eligible(c: ChatState): Boolean {
        return titleOf(c) != null
    }

    /**
     * Fork repoint: upstream read vm.allConversations (absent in fork); uses the open conversation's title when it
     * matches, else the chat id so nothing is silently dropped.
     */
    private fun titleOf(c: ChatState): String? {
        val cur = vm?.currentConversation?.value
        if (cur != null && cur.id == c.id) cur.title.takeIf { it.isNotBlank() }?.let { return it }
        return c.id.takeIf { it.isNotBlank() }
    }

    private fun agentLabel(agent: AgentKind): String = when (agent) {
        AgentKind.AGY -> "Antigravity"
        AgentKind.CLAUDE -> "Claude Code"
        AgentKind.HERMES -> "Hermes"
        AgentKind.OPENCODE -> "OpenCode"
        AgentKind.DEEPSEEK_HARNESS -> "DeepSeek Harness"
        // No in-app backend yet for these two: mirror the labels used in AgentPicker.
    }

    private fun updateWorkingLine(now: Map<String, ChatState>) {
        val working = now.values.filter { it.state == AttentionHub.WORKING && eligible(it) }
        _workingLine.value = if (!_on.value) null else when (working.size) {
            0 -> null
            1 -> titleOf(working[0])?.let { "Working: $it" }
            else -> "${working.size} chats working"
        }
    }

    // ------------------------------------------------------------------ wording

    private val commandTools = setOf("Bash", "bash", "shell", "run_command", "item/commandExecution/requestApproval", "execCommandApproval")
    private val editTools = setOf("Edit", "Write", "MultiEdit", "NotebookEdit", "edit", "write", "patch", "item/fileChange/requestApproval", "applyPatchApproval")

    /** One line: what the chat waits for. */
    fun describe(item: Item): String = when (item.kind) {
        AttentionHub.QUESTION -> item.text.takeIf { it.isNotBlank() }?.let { "Asks: $it" } ?: "Asks a question"
        AttentionHub.PLAN -> "Plan ready for review"
        else -> {
            val t = item.text
            when {
                item.tool in commandTools && t.isNotBlank() -> "Wants to run: $t"
                item.tool in editTools -> if (t.isNotBlank()) "Wants to edit: $t" else "Wants to edit files"
                t.isNotBlank() -> "Wants to use: $t"
                else -> "Wants your approval"
            }
        }
    }

    /**
     * A command that deletes, force-pushes and the like (approved only with the phone unlocked).
     * Fork: upstream used JarvisController.bashRisk (absent); always false for now.
     */
    private fun isRisky(item: Item) = false

    /** One line, at most [max] characters: a finished chat's full reply must never sit on a lock screen. */
    private fun preview(text: String, max: Int = 120): String {
        val flat = text.replace('\n', ' ').replace('\r', ' ').trim()
        return if (flat.length <= max) flat else flat.take(max).trimEnd() + "…"
    }

    private fun endedText(c: ChatState): String = when {
        c.state == AttentionHub.FAILED -> listOfNotNull(
            "Stopped with error", c.error.takeIf { it.isNotBlank() }?.let { preview(it) }
        ).joinToString(": ")
        c.final.isNotBlank() -> preview(c.final)
        else -> duration(c)?.let { "Finished in $it" } ?: "Finished"
    }

    private fun duration(c: ChatState): String? {
        if (c.started <= 0 || c.ended <= c.started) return null
        val s = (c.ended - c.started) / 1000
        return when {
            s < 60 -> "${s}s"
            s < 3600 -> "${s / 60}m ${s % 60}s"
            else -> "${s / 3600}h ${(s % 3600) / 60}m"
        }
    }

    // ------------------------------------------------------------------ banner

    /**
     * No timer: a banner stays until the user swipes it away, closes it, opens it, goes to that chat, its request is
     * answered, a newer banner takes its place or the app goes to the background.
     */
    private fun showBanner(c: ChatState, kind: BannerKind, item: Item?) {
        val cur = _banner.value
        // a request of another chat stays up; a "finished" does not push it away
        if (cur != null && cur.kind == BannerKind.NEEDS && cur.chatId != c.id && kind != BannerKind.NEEDS) return
        val title = titleOf(c) ?: return
        val text = if (item != null) describe(item) else endedText(c)
        val k = ++bannerKey
        _banner.value = Banner(c.id, c.agent, title, kind, text, item, item != null && AttentionHub.canAnswerOutside(c, item), k)
    }

    // ------------------------------------------------------------------ notifications

    private fun nm() = NotificationManagerCompat.from(app)

    private fun cancel(tag: String) {
        if (!started) return
        runCatching { nm().cancel(tag, NOTIF_ID) }
    }

    /** The chat's notifications are no longer needed (it was answered, or opened from them). */
    fun cancelFor(chatId: String) {
        cancel(TAG_NEEDS + chatId)
        cancel(TAG_DONE + chatId)
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val sys = app.getSystemService(NotificationManager::class.java) ?: return
        if (sys.getNotificationChannel(CH_NEEDS) == null) {
            sys.createNotificationChannel(NotificationChannel(CH_NEEDS, "Chats needing you", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A chat waits for an approval or an answer"
            })
        }
        if (sys.getNotificationChannel(CH_DONE) == null) {
            sys.createNotificationChannel(NotificationChannel(CH_DONE, "Finished chats", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A chat finished or stopped with an error"
            })
        }
    }

    private fun canPost(): Boolean = started && runCatching { nm().areNotificationsEnabled() }.getOrDefault(false)

    private fun notify(tag: String, n: android.app.Notification) {
        runCatching { nm().notify(tag, NOTIF_ID, n) }
    }

    private fun postNeeds(c: ChatState, alert: Boolean) {
        val item = c.waiting.firstOrNull() ?: return
        if (!canPost()) return
        val title = titleOf(c) ?: return
        ensureChannels()
        val text = describe(item)
        val big = buildString {
            append(text)
            item.detail.takeIf { it.isNotBlank() && it != item.text }?.let { append('\n').append(it) }
            if (c.waiting.size > 1) append('\n').append("+${c.waiting.size - 1} more waiting")
        }
        val b = NotificationCompat.Builder(app, CH_NEEDS)
            .setSmallIcon(R.drawable.ic_notif_attention)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(agentLabel(c.agent))
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setWhen(item.since.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openIntent(c))
            .setAutoCancel(true)
            .setOnlyAlertOnce(!alert)
            .setSilent(!alert)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CH_NEEDS, "A chat needs you"))
        var actions = 0
        if (AttentionHub.canAnswerOutside(c, item)) {
            if (AttentionHub.isYesNo(item)) {
                // before Android 12 an action cannot ask to unlock: a risky command is approved in the app only
                if (Build.VERSION.SDK_INT >= 31 || !isRisky(item)) {
                    b.addAction(answerAction(c, item, "approve", null, "Approve", unlock = true)); actions++
                }
                b.addAction(answerAction(c, item, "deny", null, if (item.kind == AttentionHub.PLAN) "Keep planning" else "Deny", unlock = false)); actions++
            } else {
                item.options.take(3).forEach { o -> b.addAction(answerAction(c, item, "answer", o, o, unlock = true)); actions++ }
            }
        }
        if (actions < 3) b.addAction(0, "Open", openIntent(c))
        notify(TAG_NEEDS + c.id, b.build())
    }

    private fun postDone(c: ChatState) {
        if (!canPost()) return
        val title = titleOf(c) ?: return
        ensureChannels()
        val failed = c.state == AttentionHub.FAILED
        val text = endedText(c)
        val sub = listOfNotNull(
            agentLabel(c.agent),
            duration(c)?.takeIf { !failed && c.final.isNotBlank() }?.let { "in $it" }
        ).joinToString(" · ")
        val b = NotificationCompat.Builder(app, CH_DONE)
            .setSmallIcon(if (failed) R.drawable.ic_notif_attention else R.drawable.ic_home_check)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(sub)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setWhen(c.ended)
            .setShowWhen(true)
            .setContentIntent(openIntent(c))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CH_DONE, "A chat finished"))
            .addAction(replyAction(c, title))
            .addAction(0, "Open", openIntent(c))
        notify(TAG_DONE + c.id, b.build())
    }

    /** After a reply from the notification: says it was sent (or why not), quietly. */
    fun showReplyResult(chatId: String, agent: AgentKind, error: String?) {
        if (!canPost()) return
        ensureChannels() // this may be the first post of a fresh process
        if (error == null) {
            cancel(TAG_DONE + chatId)
            return
        }
        val title = vm?.currentConversation?.value?.takeIf { it.id == chatId }?.title ?: "Gemini"
        val n = NotificationCompat.Builder(app, CH_DONE)
            .setSmallIcon(R.drawable.ic_notif_attention)
            .setContentTitle(title)
            .setContentText("Reply failed: $error")
            .setContentIntent(openIntent(chatId, agent))
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        notify(TAG_DONE + chatId, n)
    }

    private fun publicVersion(channel: String, text: String) = NotificationCompat.Builder(app, channel)
        .setSmallIcon(R.drawable.ic_notif_attention)
        .setContentTitle("Gemini")
        .setContentText(text)
        .build()

    private fun openIntent(c: ChatState) = openIntent(c.id, c.agent)

    private fun openIntent(chatId: String, agent: AgentKind): PendingIntent =
        PendingIntent.getActivity(
            app, ("open|$chatId").hashCode(),
            HomeLinks.intent(app, HomeLinks.Target.Chat(agent, chatId)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun receiverIntent(action: String, c: ChatState) = Intent(app, AttentionActionReceiver::class.java)
        .setAction(action)
        .putExtra(AttentionActionReceiver.EXTRA_CHAT, c.id)
        .putExtra(AttentionActionReceiver.EXTRA_AGENT, c.agent.name)

    private fun answerAction(c: ChatState, item: Item, action: String, answer: String?, title: String, unlock: Boolean): NotificationCompat.Action {
        val i = receiverIntent(AttentionActionReceiver.ACTION_ANSWER, c)
            .putExtra(AttentionActionReceiver.EXTRA_ITEM, item.id)
            .putExtra(AttentionActionReceiver.EXTRA_DO, action)
            .putExtra(AttentionActionReceiver.EXTRA_ANSWER, answer)
        val pi = PendingIntent.getBroadcast(app, "$action|${c.id}|${item.id}|$answer".hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action.Builder(0, title, pi).setAuthenticationRequired(unlock).build()
    }

    private fun replyAction(c: ChatState, title: String): NotificationCompat.Action {
        val input = RemoteInput.Builder(AttentionActionReceiver.KEY_REPLY).setLabel("Reply to $title").build()
        // the typed text is added to the intent: it must stay mutable
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val pi = PendingIntent.getBroadcast(app, "reply|${c.id}".hashCode(), receiverIntent(AttentionActionReceiver.ACTION_REPLY, c), flags)
        return NotificationCompat.Action.Builder(0, "Reply", pi)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            // a message makes the agent act: not from a locked phone
            .setAuthenticationRequired(true)
            .build()
    }
}
