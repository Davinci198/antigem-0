package com.example.gemini.i18n
object L {
    object agent {
        object codexChatBackend {
            val accountUsageLimitsAndSettings: String = "Account, usage limits and settings"
            val attachment: String = "Attachment"
            val chat: String = "Chat"
            val checking: String = "Checking…"
            val codexChat: String = "Codex Chat"
            val codexDidNotTakeTheMessage: String = "Codex did not take the message"
            val copyThisChatIntoANew: String = "Copy this chat into a new one"
            fun couldNotLoadThisChatMessage(message: Any?): String = "Could not load this chat: {message}".replace("{message}", (message ?: "null").toString())
            val couldNotStartTheCodexChat: String = "Could not start the Codex chat"
            val error: String = "Error"
            val mcpServersCodexCanUse: String = "MCP servers Codex can use"
            val noModelsSignInToCodex: String = "No models: sign in to Codex in Settings → Codex."
            val notInstalled: String = "Not installed"
            val notSignedIn: String = "Not signed in"
            val pickTheModel: String = "Pick the model"
            val planModePlanBeforeChangingAnything: String = "Plan mode: plan before changing anything (or: /plan the task)"
            val ready: String = "Ready"
            fun reconnectingO(o: Any?): String = "Reconnecting… {o}".replace("{o}", (o ?: "null").toString())
            val reviewTheUncommittedChangesOrReview: String = "Review the uncommitted changes (or: /review what to check)"
            val serverOffline: String = "Server offline"
            val serverUpdateNeeded: String = "Server update needed"
            val startANewCodexChat: String = "Start a new Codex chat"
            val summarizeTheChatSoFarTo: String = "Summarize the chat so far to free up context"
            val turnedOffOnTheServer: String = "Turned off on the server"
            val unknownError: String = "Unknown error"
            val whatToDo: String = "what to do"
        }
        object dshBridgeClient {
            val connectionFailed: String = "connection failed"
            val couldNotArchive: String = "Could not archive"
            val couldNotCancel: String = "Could not cancel"
            val couldNotDeleteTheChat: String = "Could not delete the chat"
            val couldNotInstallThePlugin: String = "Could not install the plugin"
            val couldNotListThePlugins: String = "Could not list the plugins"
            val couldNotListTheVersions: String = "Could not list the versions"
            val couldNotReadThePlugin: String = "Could not read the plugin"
            val couldNotRemoveThePlugin: String = "Could not remove the plugin"
            val couldNotRename: String = "Could not rename"
            val couldNotStop: String = "Could not stop"
            val couldNotStopTheCommand: String = "Could not stop the command"
            val couldNotSwitchTheBundle: String = "Could not switch the bundle"
            val couldNotSwitchTheModel: String = "Could not switch the model"
            val couldNotSwitchThePlugin: String = "Could not switch the plugin"
            val couldNotUpdateThePlugin: String = "Could not update the plugin"
            val deepseekHarnessDidNotRestart: String = "DeepSeek Harness did not restart"
            val deepseekHarnessDidNotStart: String = "DeepSeek Harness did not start"
            val deepseekHarnessDidNotStop: String = "DeepSeek Harness did not stop"
            val deepseekHarnessDidNotTakeThe: String = "DeepSeek Harness did not take the answer"
            val noRequests: String = "no requests"
        }
    }
    object codex {
        object providers {
            fun contextValue(context: Any?): String = "{context} context".replace("{context}", (context ?: "null").toString())
            fun contextValueOutputValue(context: Any?, output: Any?): String = "{context} context · {output} output".replace("{context}", (context ?: "null").toString()).replace("{output}", (output ?: "null").toString())
            fun couldNotMoveTheChatToValue(model: Any?): String = "Could not move the chat to {model}".replace("{model}", (model ?: "null").toString())
            fun effortsValue(range: Any?): String = "efforts {range}".replace("{range}", (range ?: "null").toString())
            val failed: String = "Failed"
            fun movingTheChatToValue(model: Any?): String = "Moving the chat to {model}…".replace("{model}", (model ?: "null").toString())
            val noReasoning: String = "no reasoning"
            val theServerRefused: String = "The server refused"
        }
    }
}
