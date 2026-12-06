package com.example.gemini.ui.chat

import com.example.gemini.data.agent.ChatSessionStore

/**
 * Routes a shade / notification reply into the normal chat of its agent. Deliberately minimal: the target
 * conversation is looked up in the session store and made current, then the text is sent through the exact
 * path the composer uses (ChatViewModel.sendMessage → the owning agent backend). This is the fork's stand-in
 * for upstream's JarvisDriver, which does not exist here.
 *
 * If the conversation is not loaded in the local store the reply fails with a clear message (the notification
 * action then shows it via AgentNotifier.showReplyResult). Opening that chat is handled by the notification's
 * own HomeLinks intent, not by this router.
 */
object ChatReplyRouter {
    fun route(viewModel: ChatViewModel, chatId: String, text: String): Result<Unit> {
        val t = text.trim()
        if (t.isEmpty()) return Result.failure(IllegalStateException("Empty reply"))
        val store = ChatSessionStore.current()
            ?: return Result.failure(IllegalStateException("No chat session open"))
        return runCatching {
            // selectConversation dispatches by the owning agent, so this works for every backend,
            // not only the AGY list. Verify afterwards: a unknown id must not send into whatever
            // chat happened to be open.
            if (store.currentConversation.value?.id != chatId) viewModel.selectConversation(chatId)
            val now = store.currentConversation.value?.id
            check(now == chatId) { "Conversation $chatId is not loaded" }
            viewModel.sendMessage(t)
        }.map { Unit }
    }
}
