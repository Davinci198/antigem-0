package com.example.gemini.i18n
object L {
    object agent {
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

    object checkpoint {
        object projectCheckpoints {
            val theBridgeDidNotAnswer: String = "The bridge did not answer"
            val beforeEveryMessageYouSendClaude: String = "Before every message you send (Claude Code, Codex, OpenCode or Antigravity), AntiGem saves a hidden copy of the project's files. Each message then gets a restore point: go back to before it, with a preview of every file that changes. Your own git history, branches, staging and stashes are never touched."
            val checkpoints: String = "Checkpoints"
            val noCheckpointsAreMadeTheDefault: String = "No checkpoints are made (the default)"
            val projectsIChoose: String = "Projects I choose"
            val aNewChatInAProject: String = "A new chat in a project asks once whether to keep checkpoints for it"
            val allGitProjects: String = "All git projects"
            val everyGitProjectGetsCheckpointsTurn: String = "Every git project gets checkpoints (turn single projects off below)"
            val checkpointsWorkInGitProjectsOnly: String = "Checkpoints work in git projects only (a folder with git init done). Nested repositories inside a project are saved too."
            val keep: String = "Keep"
            val deleteCheckpointsOlderThan: String = "Delete checkpoints older than"
            val atMostPerChat: String = "At most per chat"
            val noLimit: String = "No limit"
            val spacePerProject: String = "Space per project"
            val skipFilesLargerThan: String = "Skip files larger than"
            val oldCheckpointsAreRemovedAutomaticallyThe: String = "Old checkpoints are removed automatically (the oldest first when a project uses too much space). Deleting old ones never breaks newer ones: each checkpoint is complete on its own."
            val turnCheckpointsOnAboveThenStart: String = "Turn checkpoints on above, then start a chat in a project."
            val noProjectHasCheckpointsYetThey: String = "No project has checkpoints yet. They appear here after the first message in a project."
            val goodToKnow: String = "Good to know"
            val onlyFilesInsideTheProjectGo: String = "Only files inside the project go back. Packages the agent installed, files outside the project, servers it started or things it sent are not undone."
            val filesYourGitignoreIgnoresAndNode: String = "Files your .gitignore ignores (and node_modules, .gradle, caches) are not saved and never changed by a restore."
            val aRestoreFirstSavesTheFiles: String = "A restore first saves the files as they are, so “Undo restore” always works."
            val goingBackInAChatEdit: String = "Going back in a chat (Edit) only changes the chat. Files go back only through a restore point."
            val theCopiesLiveWithTheBridge: String = "The copies live with the bridge (~/.antigem_bridge/checkpoints), on the machine where the project is."
            val deleteAllCheckpoints: String = "Delete all checkpoints?"
            fun everyCheckpointOfNameIsDeleted(name: Any, formatBytes: Any): String = "Every checkpoint of {name} is deleted ({formatBytes} freed). The project's own files and git are not touched. New checkpoints start again with the next message when the project is still on.".replace("{name}", name.toString()).replace("{formatBytes}", formatBytes.toString())
            val alsoForgetMyAnswerForThis: String = "Also forget my answer for this project"
            fun allCheckpointsOfNameDeleted(name: Any): String = "All checkpoints of {name} deleted".replace("{name}", name.toString())
            val deleteAll: String = "Delete all"
            val somethingWentWrong: String = "Something went wrong"
            val savingCheckpoints: String = "Saving checkpoints"
            val folderNotFound: String = "Folder not found"
            val checkpointsAreOff: String = "Checkpoints are off"
            val notAGitRepository: String = "Not a git repository"
            val offForThisProject: String = "Off for this project"
            val runGitInitInThisFolder: String = "Run git init in this folder to start checkpoints."
            val history: String = "History"
            val cleanOld: String = "Clean old"
            val cleanOldCheckpoints: String = "Clean old checkpoints"
            fun deleteTheCheckpointsOfNameOlder(name: Any): String = "Delete the checkpoints of {name} older than:".replace("{name}", name.toString())
            val newerCheckpointsStayAndKeepWorking: String = "Newer checkpoints stay and keep working."
            val noCheckpointsLeft: String = "No checkpoints left."
            val beforeARestore: String = "Before a restore"
            val message: String = "Message"
            val undoPoint: String = "undo point"
            val sentWhileWorking: String = "sent while working"
            fun keepCheckpointsForName(name: Any): String = "Keep checkpoints for {name}?".replace("{name}", name.toString())
            val beforeEachMessageAntigemSavesA: String = "Before each message, AntiGem saves a hidden copy of this project's files. Every message then gets a restore point: go back to before it, with a preview of each file that changes. Your git history, branches and staging stay untouched."
            val thisFolderIsNotAGit: String = "This folder is not a git repository. Checkpoints only work in git projects: they start once you run git init here."
            val youCanChangeThisAnyTime: String = "You can change this any time in Settings → Project checkpoints."
            val keepCheckpoints: String = "Keep checkpoints"
            val notForThisProject: String = "Not for this project"
            fun deletedCheckpointsFreed(count: Any, formatBytes: Any): String {
                val template = if ((count as? Number)?.toInt() == 1) "Deleted {count} checkpoint · {formatBytes} freed" else "Deleted {count} checkpoints · {formatBytes} freed"
                return template.replace("{count}", count.toString()).replace("{formatBytes}", formatBytes.toString())
            }
        }
        object restore {
            val chatAndFiles: String = "Chat and files"
            val theChatGoesBackToBefore: String = "The chat goes back to before this message (its text returns to the input box) and the files go back too"
            val filesOnly: String = "Files only"
            val chatOnly: String = "Chat only"
            val couldNotCompareTheFiles: String = "Could not compare the files"
            val comparingTheProjectWithThisCheckpoint: String = "Comparing the project with this checkpoint…"
            val restoring: String = "Restoring…"
            val theAgentIsStillWorkingIn: String = "The agent is still working in this chat. Stop it first, then restore."
            val whatGoesBack: String = "What goes back"
            val restoreFailedNothingWasChanged: String = "Restore failed: nothing was changed"
            val restoreChatFiles: String = "Restore chat & files"
            val restoreFiles: String = "Restore files"
            val restoreChat: String = "Restore chat"
            val restoreUndoneTheFilesAreAs: String = "Restore undone: the files are as they were right before it."
            val undoThatRestore: String = "Undo that restore"
            val goBackToBeforeThisMessage: String = "Go back to before this message"
            val restoreThisCheckpoint: String = "Restore this checkpoint"
            val noFileChangesTheProjectsFiles: String = "No file changes: the project's files are already as they were at this point."
            fun recreatedComeBack(recreated: Any): String = "{recreated} come back".replace("{recreated}", recreated.toString())
            val tapAFileToSeeExactly: String = "Tap a file to see exactly what changes in it."
            val comesBack: String = "comes back"
            val binary: String = "binary"
            val aBinaryFileItIsPut: String = "A binary file: it is put back as it was."
            fun valueMoreLines(value: Any): String = "… {value} more lines".replace("{value}", value.toString())
            fun valueChangedBack(value: Any): String = "{value} changed back".replace("{value}", value.toString())
            fun valueBroughtBack(value: Any): String = "{value} brought back".replace("{value}", value.toString())
            val filesRestored: String = "Files restored"
            val filesRestoredWithProblems: String = "Files restored, with problems"
            val nothingHadToChange: String = "Nothing had to change."
            val theChatWentBackTooThe: String = "The chat went back too: the message is in the input box."
            val couldNotUndo: String = "Could not undo"
            val undoFiles: String = "Undo files"
            val undoRestore: String = "Undo restore"
            fun valueMinAgo(value: Any): String = "{value} min ago".replace("{value}", value.toString())
            fun valueHAgo(value: Any): String = "{value} h ago".replace("{value}", value.toString())
            fun otherChatsStillRunning(count: Any): String {
                val template = if ((count as? Number)?.toInt() == 1) "{count} other chat is still running in this project and may change files again after the restore." else "{count} other chats are still running in this project and may change files again after the restore."
                return template.replace("{count}", count.toString())
            }
            val onlyTheProjectFilesGoBack: String = "Only the project files go back; the chat stays as it is"
            val undoBringsTheFilesBackThe: String = "Undo brings the files back; the chat part can't be undone."
            fun filesStayAsTheyAreNow(count: Any): String = "Files stay as they are now ({count} would differ from this checkpoint).".replace("{count}", count.toString())
            val filesStayAsTheyAreNow2: String = "Files stay as they are now."
            fun countChanged(count: Any): String = "{count} changed".replace("{count}", count.toString())
            fun countRemoved(count: Any): String = "{count} removed".replace("{count}", count.toString())
        }
    }
    object common {
        val allow: String = "Allow"
        val always: String = "Always"
        val cancel: String = "Cancel"
        val close: String = "Close"
        val copied: String = "Copied"
        val done: String = "Done"
        val hide: String = "Hide"
        val settings: String = "Settings"
        val name: String = "Name"
        val never: String = "Never"
        val off: String = "Off"
        val on: String = "On"
        val back: String = "Back"
        val delete: String = "Delete"
        val justNow: String = "just now"
        val loading: String = "Loading…"
        val projects: String = "Projects"
        val tryAgain: String = "Try again"
    }
    object components {
        object a11y {
            val keyEscape: String = "Escape"
            val keySlash: String = "Slash"
            val keyDash: String = "Dash"
            val keyHome: String = "Home"
            val keyEnd: String = "End"
            val keyUp: String = "Up arrow"
            val keyDown: String = "Down arrow"
            val keyLeft: String = "Left arrow"
            val keyRight: String = "Right arrow"
            val keyTab: String = "Tab"
            val keyPageUp: String = "Page up"
            val keyPageDown: String = "Page down"
            val keyControl: String = "Control"
            val keyAlt: String = "Alt"
            val keyOff: String = "Off"
            val keyActive: String = "Active for the next key"
            val keyLocked: String = "Locked"
            val keyShift: String = "Shift"
            val keyEnter: String = "Enter"
            val keyBackspace: String = "Backspace"
            val keyDelete: String = "Delete"
            val keyInsert: String = "Insert"
            val keySpace: String = "Space"
            val keySessionsMenu: String = "Sessions menu"
            val keyKeyboard: String = "Keyboard"
            val keyPaste: String = "Paste"
            fun swipeUpForName(name: Any): String = "Swipe up: {name}".replace("{name}", name.toString())
            val lockOrUnlock: String = "Lock or unlock"
            val showPassword: String = "Show password"
            val hidePassword: String = "Hide password"
            val agentsStatus: String = "Show agents' status"
            fun viewArtifacts(count: Any): String {
                val template = if ((count as? Number)?.toInt() == 1) "View 1 artifact" else "View {count} artifacts"
                return template.replace("{count}", count.toString())
            }
            val expanded: String = "Expanded"
            val collapsed: String = "Collapsed"
            fun agentStatusValue(value: Any): String = "Agent status: {value}".replace("{value}", value.toString())
            fun removeName(name: Any): String = "Remove {name}".replace("{name}", name.toString())
            val recording: String = "Recording"
            val recordingPaused: String = "Recording paused"
            fun quotaLeft(value: Any): String = "{value} left".replace("{value}", value.toString())
            fun quotaLeftWeekly(value: Any): String = "{value} left this week".replace("{value}", value.toString())
            val currentPage: String = "Current page"
            val showMessageActions: String = "Show message actions"
            val hideMessageActions: String = "Hide message actions"
            val viewImage: String = "View image"
            val image: String = "Image"
            fun codeBlockLabel(language: Any, lines: Any): String = "{language} code, {lines}".replace("{language}", language.toString()).replace("{lines}", lines.toString())
            fun tokenUsage(input: Any, output: Any): String = "{input} input tokens, {output} output tokens".replace("{input}", input.toString()).replace("{output}", output.toString())
            val moveEarlier: String = "Move earlier"
            val moveLater: String = "Move later"
            val readTerminalOutput: String = "Read terminal output"
            val openTerminalSessions: String = "Open terminal sessions"
            val terminalOutput: String = "Terminal output"
            val gitModified: String = "Modified"
            val gitAdded: String = "Added"
            val gitDeleted: String = "Deleted"
            val gitRenamed: String = "Renamed"
            val gitCopied: String = "Copied"
            val gitTypeChanged: String = "Type changed"
            val gitUntracked: String = "Untracked"
            val gitConflict: String = "Conflict"
        }
        object floatingMascot {
            val heyThere: String = "Hey there! 😊"
            val helloFriend: String = "Hello, friend! ✨"
            val heheThatTickles: String = "Hehe, that tickles! 😆"
            val needAHand: String = "Need a hand? ✨"
            val imGemmy: String = "I'm Gemmy! 💜"
            val letsBuildSomethingCool: String = "Let's build something cool 🚀"
            val bugsWhere: String = "Bugs? Where?! 🐛"
            val youreDoingGreat: String = "You're doing great! 🌟"
            val coffeeBreak: String = "Coffee break? ☕"
            val whereAreWeGoing: String = "Where are we going?"
            val upWeGo: String = "Up we go! 🎈"
            val carefulWithMe: String = "Careful with me!"
            val woohoo: String = "Woohoo!"
            val oof: String = "Oof!"
            val woahDizzy: String = "Woah… dizzy… 😵‍💫"
            val theRoomIsSpinning: String = "The room is spinning… 💫"
            val heyStopPoking: String = "Hey! Stop poking! 😤"
            val grrThatsEnough: String = "Grr… that's enough! 😠"
            val huhImAwake: String = "Huh?! I'm awake! 😳"
            val fiveMoreMinutes: String = "Five more minutes… 😪"
            val whaOhHi: String = "Wha— oh, hi! 👀"
            val onIt: String = "On it! 🛠️"
            val agentIsCooking: String = "Agent is cooking 🍳"
            val taDa: String = "Ta-da! 🎉"
            val allFinished: String = "All finished! 🙌"
            val dance: String = "Dance"
            val nap: String = "Nap"
            val letsDance: String = "Let's dance! 💃"
            val napTime: String = "Nap time… 😴"
            val byeBye: String = "Bye bye! 👋"
        }
    }
    object attention {
    object notifier {
        val needsYouChannel: String = "A chat needs you"
        val needsYouChannelInfo: String = "An agent asks for your approval or an answer"
        val finishedChannel: String = "Chat finished"
        val finishedChannelInfo: String = "An agent finished its work or stopped with an error"
        fun wantsToRunValue(value: String): String = "Wants to run: {value}".replace("{value}", value)
        fun wantsToEditValue(value: String): String = "Wants to edit {value}".replace("{value}", value)
        val wantsToEditFiles: String = "Wants to edit files"
        fun wantsToUseValue(value: String): String = "Wants to use {value}".replace("{value}", value)
        val wantsYourApproval: String = "Waiting for your approval"
        fun asksValue(value: String): String = "Asks: {value}".replace("{value}", value)
        val asksAQuestion: String = "Asks you a question"
        val planReady: String = "Plan ready for your review"
        fun moreWaiting(n: Int): String = (if (n == 1) "+{count} more waiting" else "+{count} more waiting").replace("{count}", n.toString())
        val finished: String = "Finished"
        fun finishedInValue(value: String): String = "Finished in {value}".replace("{value}", value)
        val stoppedWithError: String = "Stopped with an error"
        val approve: String = "Approve"
        val deny: String = "Deny"
        val open: String = "Open"
        val reply: String = "Reply"
        fun replyToValue(value: String): String = "Reply to {value}".replace("{value}", value)
        val aChatNeedsYou: String = "A chat needs your approval or an answer"
        val aChatFinished: String = "A chat finished"
        fun chatUpdates(n: Int): String = (if (n == 1) "{count} chat update" else "{count} chat updates").replace("{count}", n.toString())
        fun sentToValue(value: String): String = "Sent to {value}".replace("{value}", value)
        fun didNotWorkValue(value: String): String = "Didn't work: {value}".replace("{value}", value)
        fun workingOnValue(value: String): String = "Working: {value}".replace("{value}", value)
        fun chatsWorking(n: Int): String = (if (n == 1) "{count} chat working" else "{count} chats working").replace("{count}", n.toString())
    }
    object banner {
        val dismiss: String = "Dismiss"
    }
    object settings {
        val needsYou: String = "Notify when a chat needs you"
        val needsYouInfo: String = "Approvals and questions from any chat, with Approve and Deny in the notification. Approving from the lock screen asks you to unlock first."
        val finished: String = "Notify when a chat finishes"
        val finishedInfo: String = "With the start of its answer and a Reply field. Also when it stops with an error."
        val banner: String = "Banner while AntiGem is open"
        val bannerInfo: String = "When another chat needs you or finishes, a small banner at the top instead of a notification."
        val soundAndPopUp: String = "Sound and pop-up"
        val soundAndPopUpInfo: String = "Android's settings for these notifications"
        val notificationsOff: String = "Notifications are turned off for AntiGem. Tap to turn them on."
        val chatNotifications: String = "Chat notifications"
        val chatNotificationsInfo: String = "Notifications and the in-app banner when a chat needs you or finishes. Off: AntiGem shows none of them."
    }
    object pet {
        fun needsYouValue(value: String): String = "👋 {value} needs you".replace("{value}", value)
        val chatFailed: String = "Uh-oh, a chat hit an error 😵"
        val openChat: String = "Open chat"
        val float: String = "Float"
    }
    object glance {
        fun waitingForYouValue(value: String): String = "Waiting for you · {value}".replace("{value}", value)
        fun workingValue(value: String): String = "Working · {value}".replace("{value}", value)
        fun finishedAgoValue(value: String): String = "Finished · {value} ago".replace("{value}", value)
        val stopped: String = "Stopped"
        val answerInChat: String = "Answer it in the chat (Open chat or Float)."
        val stop: String = "Stop"
        fun stepRun(value: String): String = "Running: {value}".replace("{value}", value)
        fun stepRead(value: String): String = "Reading {value}".replace("{value}", value)
        fun stepEdit(value: String): String = "Editing {value}".replace("{value}", value)
        fun stepSearch(value: String): String = "Searching: {value}".replace("{value}", value)
        fun stepWeb(value: String): String = "Web: {value}".replace("{value}", value)
        fun stepAgent(value: String): String = "Subagent: {value}".replace("{value}", value)
        fun stepTool(value: String): String = "Using {value}".replace("{value}", value)
    }
    object agentNotifier {
        val keepPlanning: String = "Keep planning"
    }
    }
    object pets {
        object common {
        fun imName(name: String, emoji: String): String = "I'm {name}! {emoji}".replace("{name}", name).replace("{emoji}", emoji)
            val treat: String = "Treat"
            val yum: String = "Yum! 😋"
        }
        object settings {
            val title: String = "Pets"
            val subtitle: String = "Your floating buddy: pick one, its look, how it behaves and how much battery it may use"
            val editTitle: String = "Customize pet"
            val editSubtitle: String = "Try its moves, pick its colors and name"
            val showPet: String = "Show a floating pet"
            val showPetSub: String = "Drag, fling, tap, double-tap or long-press it. It reacts while the agent works."
            val hiddenNow: String = "Hidden from its menu until the app restarts"
            val showNow: String = "Show now"
            val choose: String = "Choose your pet"
            val chooseSub: String = "Tap a pet to say hi, hold it for its signature move. The gear opens its colors, name and more."
            val use: String = "Use"
            val inUse: String = "In use"
            val customize: String = "Customize"
            val sizeLook: String = "Size & look"
            val size: String = "Size"
            val opacity: String = "Opacity"
            val behaviour: String = "Behaviour"
            val activity: String = "Tricks on its own"
            val activityRare: String = "Rare"
            val activityNormal: String = "Normal"
            val activityOften: String = "Often"
            val wander: String = "Wander around"
            val wanderSub: String = "Off: it stays where you put it"
            val sleepAfter: String = "Falls asleep when left alone"
            fun secondsShort(n: Int): String = "{n} s".replace("{n}", n.toString())
            fun minutesShort(n: Int): String = "{n} min".replace("{n}", n.toString())
            val speech: String = "Speech bubbles"
            val bubbleTime: String = "Bubble time"
            val agentReact: String = "React to the agent"
            val agentReactSub: String = "Thinks while the agent works and celebrates when it finishes"
            val effects: String = "Effects"
            val effectsSub: String = "Hearts, sparkles and each pet's own effects (foxfire, snow, bubbles…)"
            val haptics: String = "Vibrate on touch"
            val hideKeyboard: String = "Hide while typing"
            val hideKeyboardSub: String = "Out of the way while the keyboard is open"
            val outside: String = "Outside AntiGem"
            val showOutside: String = "Show over other apps"
            val showOutsideSub: String = "Stays on the home screen and over other apps after you leave AntiGem. Only the pet itself takes touches."
            val needsOverlay: String = "Needs the “Display over other apps” permission"
            val showOutsideWhen: String = "When"
            val whileAgentWorks: String = "While an agent works"
            val whileAgentWorksSub: String = "Comes out when an agent starts working and leaves a few seconds after it finishes. Hide on its menu puts it away until you open AntiGem again."
            val alwaysOutsideSub: String = "Hide on its menu puts it away until you open AntiGem again."
            fun hiddenOutside(name: String): String = "{name} is hidden until you open AntiGem again".replace("{name}", name)
            val power: String = "Battery & smoothness"
            val powerSub: String = "A still pet uses no CPU or GPU at all: drawing stops and it only wakes up to blink or do a trick."
            val saver: String = "Saver"
            val balanced: String = "Balanced"
            val lively: String = "Lively"
            val always: String = "Always on"
            val custom: String = "Custom"
            val saverSub: String = "Goes still 2 s after you leave it · 20 fps while floating · 30 fps while moving"
            val balancedSub: String = "Goes still 5 s after you leave it · 30 fps while floating · full speed while moving"
            val livelySub: String = "Stays animated for 15 s after each touch or trick · 30 fps while floating"
            val alwaysSub: String = "Never goes still: it keeps bobbing and breathing the whole time"
            val customSub: String = "Your own mix of the values below"
            fun alwaysWarning(fps: Int): String = "Always animated: the pet is drawn up to {fps} times a second for as long as the app is open. This uses some battery all the time.".replace("{fps}", fps.toString())
            val goStill: String = "Goes still after"
            val idleFps: String = "Frame rate while floating"
            val moveFps: String = "Frame rate while moving"
            fun fps(n: Int): String = "{n} fps".replace("{n}", n.toString())
            val screenRate: String = "Screen"
            val restoreDefaults: String = "Restore defaults"
            val tryIt: String = "Try it"
            val tryHi: String = "Hi"
            val tryTap: String = "Tap"
            val tryThink: String = "Think"
            val tryStopThinking: String = "Stop thinking"
            val trySpin: String = "Spin"
            val tryDizzy: String = "Dizzy"
            val tryAngry: String = "Angry"
            fun useName(name: String): String = "Use {name}".replace("{name}", name)
            fun isYourPet(name: String): String = "{name} is your pet".replace("{name}", name)
            fun nicknameHint(name: String): String = "Leave empty to call it {name}".replace("{name}", name)
            val colors: String = "Colors"
            val resetLook: String = "Reset its look and name"
            val outsideDoubleTap: String = "Double-tap"
            val tapNothing: String = "Nothing (spin)"
            val tapFloat: String = "Floating window"
            val tapApp: String = "Open in AntiGem"
            val tapNothingSub: String = "It spins, as before. Its long-press menu can still open the chat."
            val tapChatSub: String = "Opens the chat that needs you: the one waiting for your answer first, else the one working."
        }
        object looks {
            val classic: String = "Classic"
            val mint: String = "Mint"
            val sunset: String = "Sunset"
            val midnight: String = "Midnight"
            val amber: String = "Amber"
            val snow: String = "Snow"
            val spirit: String = "Spirit"
            val shadow: String = "Shadow"
            val polar: String = "Polar"
            val arctic: String = "Arctic"
            val honey: String = "Honey"
            val cocoa: String = "Cocoa"
            val silver: String = "Silver"
            val retro: String = "Retro"
            val rose: String = "Rose"
            val gold: String = "Gold"
            val ginger: String = "Ginger"
            val tuxedo: String = "Tuxedo"
            val tabby: String = "Tabby"
            val ember: String = "Ember"
            val jade: String = "Jade"
            val sapphire: String = "Sapphire"
            val amethyst: String = "Amethyst"
            val lilac: String = "Lilac"
            val pumpkin: String = "Pumpkin"
            val pink: String = "Pink"
            val wild: String = "Wild"
            val blue: String = "Blue"
        }
        object gemmy {
            val name: String = "Gemmy"
            val tag: String = "Gem buddy"
            val about: String = "The original. A gumdrop gem buddy with a star antenna: waves, dances, and its star glows while the agent thinks."
            val special: String = "Sparkle"
            val specialLine: String = "Shine bright! ✨"
            val eat: String = "Star cookie! ⭐"
        }
        object kitsu {
            val name: String = "Kitsu"
            val tag: String = "Nine-tailed fox"
            val about: String = "A fox spirit with up to nine fluffy tails. They fan out when it's happy, puff up when it's annoyed and curl around it when it sleeps. Foxfire circles it while the agent thinks."
            val hello: String = "Kon kon! 🦊"
            val tap1: String = "My tails are fluffier than yours ✨"
            val tap2: String = "Want to see a fox trick? 🦊"
            val tap3: String = "Foxfire? Totally safe. Mostly. 🔥"
            val tap4: String = "Ears are for pats! 🥰"
            val tap5: String = "I'm sly, but I'm on your side 😏"
            val special: String = "Tail fan"
            val specialLine: String = "Behold my tails! ✨"
            val eat: String = "Inari! My favourite! 🦊"
            val work: String = "Foxfire on, thinking… 🔥"
            val option: String = "Tails"
        }
        object frost {
            val name: String = "Frost"
            val tag: String = "Polar bear cub"
            val about: String = "A round polar bear cub in a striped scarf, with a little wood axe (you can put it away). Chops wood, stomps snow, and snowflakes drift down while the agent works."
            val hello: String = "Hey. Chilly today, huh? ❄️"
            val tap1: String = "Brr! Your hands are warm 🧣"
            val tap2: String = "Need firewood? I've got this 🪓"
            val tap3: String = "I'm not cuddly. …Okay, a little 🐻‍❄️"
            val tap4: String = "Snow day! ❄️"
            val tap5: String = "Bear hug? 🤗"
            val special: String = "Chop"
            val specialLine: String = "Chop chop! 🪓"
            val specialNoAxe: String = "Stomp"
            val specialLineNoAxe: String = "Snow stomp! ❄️"
            val eat: String = "Fish! Fresh from the ice 🐟"
            val work: String = "Chopping through it 🪓"
            val option: String = "Little axe"
        }
        object beep {
            val name: String = "Beep"
            val tag: String = "Little robot"
            val about: String = "A tiny robot with a screen for a face: every mood gets its own screen, and a loading bar runs while the agent works. Scans, beeps and blinks its antenna."
            val hello: String = "Beep boop! Hello, human 🤖"
            val tap1: String = "Input received ✅"
            val tap2: String = "Calculating cuteness… 100% 📈"
            val tap3: String = "My circuits tingle ⚡"
            val tap4: String = "01001000 01101001! 👋"
            val tap5: String = "Have you tried turning it off and on? 🔌"
            val special: String = "Scan"
            val specialLine: String = "Scanning… all systems great ✅"
            val eat: String = "Battery charged! 🔋"
            val work: String = "Processing… ⚙️"
        }
        object mochi {
            val name: String = "Mochi"
            val tag: String = "Round cat"
            val about: String = "A soft, round cat. Twitches its whiskers, swishes its tail, flattens its ears when annoyed and loves a good stretch. Optional collar bell."
            val hello: String = "Mrrow? 🐱"
            val tap1: String = "Purr… keep going 😽"
            val tap2: String = "Is that a laser dot?! 🔴"
            val tap3: String = "I knocked your bug off the table 🐛"
            val tap4: String = "Pets first, code later 🐾"
            val tap5: String = "If it fits, I sit 📦"
            val special: String = "Stretch"
            val specialLine: String = "Stretchhh… purrr 😽"
            val eat: String = "Milk! You're the best 🥛"
            val work: String = "Watching the cursor 👀"
            val option: String = "Collar bell"
        }
        object cinder {
            val name: String = "Cinder"
            val tag: String = "Baby dragon"
            val about: String = "A baby dragon with little horns and wings that flap when it flies. Puffs smoke while the agent works (and when it's annoyed), and can breathe a small fire."
            val hello: String = "Rawr! (That means hi) 🐉"
            val tap1: String = "I'm a big scary dragon! …Almost 🐉"
            val tap2: String = "Careful, I'm a little spicy 🌶️"
            val tap3: String = "Guarding your code like treasure 💎"
            val tap4: String = "My wings are still growing 🪽"
            val tap5: String = "Cold hands? I can help 🔥"
            val special: String = "Fire puff"
            val specialLine: String = "Fwoosh! 🔥"
            val eat: String = "Spicy! I love it 🌶️"
            val work: String = "Warming up the engines 🔥"
        }
        object mist {
            val name: String = "Mist"
            val tag: String = "Little ghost"
            val about: String = "A small, friendly ghost. Floats higher than the others, ripples its hem, glows while the agent works and can vanish for a moment."
            val hello: String = "Boo! …did I scare you? 👻"
            val tap1: String = "Hehe, you can't catch me 👻"
            val tap2: String = "I float, therefore I am ☁️"
            val tap3: String = "Spooky, but friendly 💜"
            val tap4: String = "Your bugs scare ME 🐛"
            val tap5: String = "Shh… I'm being mysterious 🌙"
            val special: String = "Vanish"
            val specialLine: String = "Now you see me… 👻"
            val specialLine2: String = "Boo! 👻"
            val eat: String = "Candy! Sweet 🍬"
            val work: String = "Haunting the code 👻"
        }
        object lotl {
            val name: String = "Lotl"
            val tag: String = "Axolotl"
            val about: String = "A smiley axolotl with feathery gills that wiggle, fluff up when it's happy and flare when it's annoyed. Bubbles rise while the agent works."
            val hello: String = "Hiii! Blub blub 💗"
            val tap1: String = "I'm smiling. I'm always smiling 😊"
            val tap2: String = "Blub! 🫧"
            val tap3: String = "I can regrow anything. Even a bad day 💗"
            val tap4: String = "Wiggle wiggle 🌊"
            val tap5: String = "Water you doing? 💧"
            val special: String = "Bubble"
            val specialLine: String = "Bubble time! 🫧"
            val pop: String = "Pop! 💥"
            val eat: String = "Shrimp! Blub-licious 🦐"
            val work: String = "Bubbling up ideas 🫧"
        }
        object packs {
            val kindName: String = "Picture pet"
            val kindTag: String = "From a pet pack"
            val kindAbout: String = "A pet made of pictures from a pet pack. It does everything the drawn pets do, with its own animations."
            val special: String = "Trick"
            val mcpTitle: String = "Pets"
            val mcpSub: String = "Make, change and choose the floating pet"
            val title: String = "Picture pets"
            val titleSub: String = "Pets made of pictures. Import a pet pack (.zip from dsh-Go, or a Codex pet), or let an AI make one for you."
            val importPack: String = "Import a pack"
            val importSub: String = "A .zip shared with you, from dsh-Go or a Codex pet"
            val makeWithAi: String = "Make one with AI"
            val makeWithAiSub: String = "Describe it, an agent draws it"
            val importing: String = "Preparing the pet…"
            fun imported(name: String): String = "{name} is ready".replace("{name}", name)
            val importFailedTitle: String = "Could not import the pack"
            val notes: String = "Notes"
            fun notesCount(n: Int): String = (if (n == 1) "{count} note" else "{count} notes").replace("{count}", n.toString())
            fun by(author: String): String = "by {author}".replace("{author}", author)
            fun statsLine(anims: Int, frames: Int, mb: String): String = "{anims} animations · {frames} frames · {mb} MB in memory".replace("{anims}", anims.toString()).replace("{frames}", frames.toString()).replace("{mb}", mb)
            fun statsLine2(pictures: Int, style: String): String = "{pictures} different pictures · {style}".replace("{pictures}", pictures.toString()).replace("{style}", style)
            val pixelArt: String = "pixel art"
            val smoothArt: String = "smooth art"
            val source: String = "Where it comes from"
            val missing: String = "This pet is not on this phone any more."
            val workAnim: String = "Picture pets while an agent works"
            val workFull: String = "Full"
            val workCalm: String = "Calm"
            val workStill: String = "Still"
            val workFullSub: String = "Their animations play the whole time."
            val workCalmSub: String = "A few seconds of animation, then short bursts now and then. Saves battery."
            val workStillSub: String = "One still picture for each state."
            fun stillNow(reason: String): String = "Still pictures for now: {reason}.".replace("{reason}", reason)
            val reasonSaver: String = "Battery Saver is on"
            val reasonAnimations: String = "Android's animations are off"
            val reasonHot: String = "the phone is hot"
            val aiTitle: String = "Make a pet with AI"
            val aiIdea: String = "Your pet"
            val aiIdeaHint: String = "e.g. a small white rabbit with long ears, pixel art"
            val aiAgent: String = "Agent"
            val aiNeedsMcp: String = "Turn on the Pets MCP for this agent first: its MCP page → Pets."
            val aiStart: String = "Start chat"
            val aiCopy: String = "Copy prompt"
            val tapLeft: String = "Tap left"
            val tapRight: String = "Tap right"
            val tickle: String = "Tickle"
            val tryStates: String = "What it does while agents work"
            val original: String = "Original"
            val hue: String = "Hue"
            val saturation: String = "Saturation"
            val brightness: String = "Brightness"
            val resetColor: String = "Reset colour"
            val motion: String = "Motion"
            val speed: String = "Speed"
            val mirror: String = "Face the other way"
            val statesTitle: String = "What each state shows"
            val statesSub: String = "States without an animation of their own borrow a similar one, or idle."
            val own: String = "Own animation"
            val borrowed: String = "Borrowed"
            val export: String = "Export"
            val exportDone: String = "Saved"
            val delete: String = "Delete"
            fun deleteConfirm(name: String): String = "Delete {name}?".replace("{name}", name)
            val deleteSub: String = "It is removed from this phone. A zip you exported stays."
            val stIdle: String = "Idle"
            val stThinking: String = "Thinking"
            val stWorking: String = "Working"
            val stJuggling: String = "Helpers working"
            val stSweeping: String = "Compacting"
            val stNotification: String = "Waiting for you"
            val stAttention: String = "Done"
            val stError: String = "Failed"
            val stCarrying: String = "Carrying"
            val stSleeping: String = "Sleeping"
            val stWaking: String = "Waking up"
        }
        object store {
            val title: String = "Pet Store"
            val subtitle: String = "More pets, made by the community"
            val bannerSub: String = "More pets, made by the community. Get one and it's yours, offline too."
            fun bannerUpdates(n: Int): String = (if (n == 1) "{count} pet has an update" else "{count} pets have an update").replace("{count}", n.toString())
            val open: String = "Open"
            val intro: String = "Pets published on GitHub. Get one to play with it; it stays on your phone."
            val refresh: String = "Refresh"
            val allSources: String = "All"
            val addSource: String = "+ Add source"
            val addTitle: String = "Add a pet source"
            val addSub: String = "A GitHub repository with pets (an index.json like AntiGem Pets has), or a link to an index.json."
            val add: String = "Add"
            fun addFailed(reason: String): String = "Could not add it: {reason}".replace("{reason}", reason)
            fun sourceError(source: String, reason: String): String = "{source}: {reason}".replace("{source}", source).replace("{reason}", reason)
            val tabAll: String = "All"
            fun tabInstalled(count: Int): String = "Installed ({count})".replace("{count}", count.toString())
            fun tabUpdates(count: Int): String = "Updates ({count})".replace("{count}", count.toString())
            val emptyAll: String = "No pets here yet."
            val emptyInstalled: String = "Pets you get from the store show here."
            val emptyUpdates: String = "Everything is up to date."
            val get: String = "Get"
            val update: String = "Update"
            val replace: String = "Get this one"
            fun downloading(percent: Int): String = "Downloading {percent}%".replace("{percent}", percent.toString())
            fun failed(reason: String): String = "Could not get it: {reason}".replace("{reason}", reason)
            fun version(version: String): String = "Version {version}".replace("{version}", version)
            fun installedVersion(version: String): String = "You have version {version}".replace("{version}", version)
            fun stats(anims: Int, frames: Int, states: Int): String = "{anims} animations · {frames} frames · {states} of 11 agent states".replace("{anims}", anims.toString()).replace("{frames}", frames.toString()).replace("{states}", states.toString())
            fun viewSource(source: String): String = "View on {source}".replace("{source}", source)
            val shareTitle: String = "Make your own pet"
            val shareSub: String = "These pets live in the AntiGem Pets repository on GitHub. See how to make one and share yours there."
            val openGithub: String = "Open on GitHub"
        }
    }
}
