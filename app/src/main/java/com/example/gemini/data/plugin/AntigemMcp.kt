package com.example.gemini.data.plugin

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.gemini.MainActivity
import com.example.gemini.data.agent.dsh.DshGuestPaths
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.remote.AndroidLocalBridgeServer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The dsh-antigem plugin's own tools, served on the app's loopback bridge at `/antigem`.
 *
 * The seven bridged servers each expose what the app can *do*; this one exposes the app itself — whether the bridge is
 * reachable at all, which sandbox a session is running under, and the two things a long turn needs a way to say
 * ("I am done" from the background, "come and look" on the screen). Every answer is a JSON object rendered into the
 * tool's text content, so a model can read it without a second call.
 */
object AntigemMcp {

    const val SERVER_NAME = "antigem"
    const val ROUTE = "/antigem"

    private const val CHANNEL_ID = "antigem-plugin"

    const val INSTRUCTIONS = "The AntiGem application itself. antigem_health reports the bridge port, the sandbox this " +
        "session runs under and which of the app's servers answer, which is the first call to make when another tool " +
        "fails. antigem_notify posts a notification, so a long job can say it finished while the app is in the " +
        "background. antigem_open brings the app to the front, antigem_open_url hands a link to the phone's browser, " +
        "antigem_clipboard copies text for the user to paste elsewhere, and antigem_device reports battery, storage, " +
        "network and screen state in one call."

    fun tools(): JSONArray = JSONArray().apply {
        put(
            JSONObject().apply {
                put("name", "antigem_health")
                put("description", "Report the bridge port, the sandbox mode, the shared workspace and whether each of " +
                    "the app's MCP servers answers. Call this first when another tool fails.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject())
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "antigem_notify")
                put("description", "Post a notification in the app. Use it to say that a long task finished.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("title", JSONObject().apply {
                            put("type", "string")
                            put("description", "Short title; defaults to AntiGem")
                        })
                        put("text", JSONObject().apply {
                            put("type", "string")
                            put("description", "One or two lines of body text")
                        })
                    })
                    put("required", JSONArray().put("text"))
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "antigem_open")
                put("description", "Bring AntiGem to the front, so a result is visible instead of only reported.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject())
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "antigem_session_journal")
                put("description", "Read a session's event journal straight from the harness's own store on disk: " +
                    "types, timestamps and the text of the last messages. Read-only. Without a sessionId it lists " +
                    "the most recent sessions first.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("sessionId", JSONObject().apply {
                            put("type", "string")
                            put("description", "The session id to read. Omit to list the recent sessions.")
                        })
                        put("last", JSONObject().apply {
                            put("type", "integer")
                            put("description", "How many of the last events to return (default 30).")
                        })
                    })
                })
            }
        )

        put(
            JSONObject().apply {
                put("name", "antigem_clipboard")
                put("description", "Copy text to the phone's clipboard, so the user can paste it into another app. " +
                    "Returns the number of characters copied.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("text", JSONObject().apply {
                            put("type", "string")
                            put("description", "The text to copy")
                        })
                    })
                    put("required", JSONArray().put("text"))
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "antigem_open_url")
                put("description", "Open an http(s) link in the phone's browser, instead of pasting the URL into the " +
                    "chat. Only http and https are opened.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("url", JSONObject().apply {
                            put("type", "string")
                            put("description", "An http(s) URL")
                        })
                    })
                    put("required", JSONArray().put("url"))
                })
            }
        )
        put(
            JSONObject().apply {
                put("name", "antigem_device")
                put("description", "Phone state in one call: battery level and whether it is charging, free storage, " +
                    "the active network, whether the screen is on and how long the phone has been up.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject())
                })
            }
        )
    }

    suspend fun call(context: Context, name: String, args: JSONObject): JSONObject = when (name) {
        "antigem_health" -> text(health(context))
        "antigem_notify" -> text(notify(context, args))
        "antigem_open" -> text(open(context))
        "antigem_session_journal" -> text(sessionJournal(context, args))
        "antigem_clipboard" -> text(clipboard(context, args))
        "antigem_open_url" -> text(openUrl(context, args))
        "antigem_device" -> text(device(context))
        else -> JSONObject().apply {
            put("isError", true)
            put("content", JSONArray().put(JSONObject().apply {
                put("type", "text")
                put("text", "Unknown tool: $name")
            }))
        }
    }

    /** The MCP text-content envelope every tool answer is wrapped in. */
    private fun text(value: JSONObject): JSONObject = JSONObject().apply {
        put("content", JSONArray().put(JSONObject().apply {
            put("type", "text")
            put("text", value.toString())
        }))
    }

    private fun health(context: Context): JSONObject {
        val prefs = runCatching { DshPreferences(context) }.getOrNull()
        val rootfs = File(context.filesDir, "ubuntu")
        val servers = listOf(
            "browser" to "/browser",
            "terminal" to "/terminal",
            "google_flow" to "/google_flow",
            "custom_plugin_developer" to "/extension_developer",
            "android_automation" to "/android",
            "notes" to "/notes",
            "theme" to "/theme",
        )
        return JSONObject().apply {
            put("app", "AntiGem")
            put("plugin", PLUGIN_NAME)
            put("pluginVersion", PLUGIN_VERSION)
            put("bridgePort", AndroidLocalBridgeServer.instance.boundPort)
            put("servers", JSONArray().apply { servers.forEach { (label, path) -> put(JSONObject().put(label, path)) } })
            put("fullAccess", prefs?.fullAccessNow() ?: false)
            put("sandboxMode", if (prefs?.fullAccessNow() == true) "danger-full-access" else "workspace-write")
            put("host", prefs?.host?.value?.name?.lowercase() ?: "proot")
            put("workspace", DshGuestPaths.SHARED_WORKSPACE)
            put("harnessInstalled", File(rootfs, DshGuestPaths.DSH_PAYLOAD).exists())
            put("nodeInstalled", File(rootfs, DshGuestPaths.NODE_BIN).canExecute())
            put("sessions", countSessions(File(rootfs, DshGuestPaths.DSH_HOME.trimStart('/') + "/sessions")))
        }
    }

    private fun countSessions(dir: File): Int {
        if (!dir.isDirectory) return 0
        return runCatching {
            dir.listFiles().orEmpty().filter { it.isDirectory }.sumOf { workspace ->
                workspace.listFiles().orEmpty().count { it.isDirectory }
            }
        }.getOrDefault(0)
    }

    /**
     * The objective event journal, read through the guest reader from the harness's own store. Without
     * a sessionId it lists the most recent sessions; with one it returns the last events, timestamps
     * included. This is exactly what the page's agent cannot get through its own read-only interface.
     */
    private suspend fun sessionJournal(context: Context, args: JSONObject): JSONObject {
        val wanted = args.optString("sessionId").takeIf { it.isNotBlank() }
        if (wanted == null) {
            val sessions = runCatching {
                com.example.gemini.data.agent.dsh.DshDiskSessions.list(context).take(12).map {
                    JSONObject().put("sessionId", it.id).put("updatedAt", it.updatedAt).put("title", it.title ?: JSONObject.NULL)
                }
            }.getOrDefault(emptyList())
            return JSONObject().put("sessions", JSONArray(sessions))
        }
        val last = args.optInt("last", 30)
        val events = runCatching {
            com.example.gemini.data.agent.dsh.DshDiskSessions.events(context, wanted, last)
        }.getOrElse { return JSONObject().put("error", "journal unreadable: ${it.message}") }
        return JSONObject()
            .put("sessionId", wanted)
            .put("events", events)
            .put("note", "Newest last. Types: turn/start, user/message, assistant/message, tool/*, turn/end.")
    }

    private fun notify(context: Context, args: JSONObject): JSONObject {
        val body = args.optString("text").takeIf { it.isNotBlank() } ?: return JSONObject().put("error", "text is required")
        val title = args.optString("title").takeIf { it.isNotBlank() } ?: "AntiGem"
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "AntiGem plugin", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val tap = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        manager?.notify(System.currentTimeMillis().toInt(), notification)
        return JSONObject().put("posted", true)
    }

    private fun open(context: Context): JSONObject {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { context.startActivity(intent) }
        return JSONObject().put("opened", true)
    }

    const val PLUGIN_NAME = "dsh-antigem"
    const val PLUGIN_VERSION = "1.1.0"

    private fun clipboard(context: Context, args: JSONObject): JSONObject {
        val text = args.optString("text")
        if (text.isBlank()) return JSONObject().put("ok", false).put("error", "text is empty")
        return runCatching {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            manager.setPrimaryClip(android.content.ClipData.newPlainText("AntiGem", text))
            JSONObject().put("ok", true).put("characters", text.length)
        }.getOrElse { JSONObject().put("ok", false).put("error", it.message ?: "clipboard refused the write") }
    }

    private fun openUrl(context: Context, args: JSONObject): JSONObject {
        val url = args.optString("url").trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return JSONObject().put("ok", false).put("error", "only http(s) urls are opened")
        }
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            JSONObject().put("ok", true).put("url", url)
        }.getOrElse {
            // Android 10+ refuses a background activity start; the page being in front is the normal case.
            JSONObject().put("ok", false).put("error", it.message ?: "no browser accepted the link")
        }
    }

    private fun device(context: Context): JSONObject {
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        val status = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val statusCode = status?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = statusCode == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            statusCode == android.os.BatteryManager.BATTERY_STATUS_FULL
        val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val active = connectivity.activeNetwork
        val caps = active?.let { connectivity.getNetworkCapabilities(it) }
        val network = when {
            caps == null -> "offline"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
        val stat = android.os.StatFs(context.filesDir.path)
        return JSONObject().apply {
            put("batteryPercent", battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY))
            put("charging", charging)
            put("screenOn", power.isInteractive)
            put("network", network)
            put("storageFreeMb", stat.availableBytes / (1024 * 1024))
            put("storageTotalMb", stat.totalBytes / (1024 * 1024))
            put("uptimeSeconds", android.os.SystemClock.elapsedRealtime() / 1000)
        }
    }

}
