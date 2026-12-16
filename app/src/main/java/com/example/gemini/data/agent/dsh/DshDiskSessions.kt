package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.domain.model.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads the chats DeepSeek Harness keeps on disk, so a conversation survives the app: the harness
 * stores one folder per session under `$DSH_HOME/sessions/<workspace>/<id>`, its title and counters in
 * `$DSH_HOME/storages/session_projcache/sessions/<id>.json`, and its log as a zstd-compressed JSONL
 * file next to it.
 *
 * Everything runs inside the container through a small Node script: the logs are zstd, which only Node
 * (and a Python 3.14 `compression.zstd`) can decode here, and only the guest has them at all.
 */
object DshDiskSessions {

    private const val TAG = "DshDiskSessions"
    private const val SCRIPT_PATH = "/root/.antigem/dsh-sessions.js"
    private const val RUN_TIMEOUT_MS = 25_000L

    /**
     * A hard ceiling on concurrent readers.
     *
     * Every reader is a full proot+node boot. A caller that loops — or a burst of store watcher hits — used to
     * put fifty of them on the phone at six spawns a second: 455% user CPU, the app killed twice by the memory
     * pressure (measured on device, 2026-12-08). Legitimate flows use one reader at a time, so a call that
     * cannot get a permit within [READER_PERMIT_WAIT_MS] answers empty instead of queueing more work.
     */
    private val readers = java.util.concurrent.Semaphore(MAX_CONCURRENT_READERS)
    private const val MAX_CONCURRENT_READERS = 4
    private const val READER_PERMIT_WAIT_MS = 5_000L

    /** One chat as the harness sees it. */
    data class DiskSession(
        val id: String,
        val title: String?,
        val updatedAt: Long,
        val turns: Int,
        val provider: String?,
        val model: String?,
        /** The guest directory the harness ran that chat in, e.g. `/root/chat`. */
        val workspace: String?,
        /** Id of the chat that spawned this one as a subagent, when it is one. */
        val parentId: String? = null,
    )

    /**
     * One readable message of a stored transcript.
     *
     * A user record carries only its text. An assistant record also carries what the harness stored beside it:
     * the step's token accounting, the model that produced it and the timestamps to price it ([stepStartMs] is
     * the `step/start` that brackets it, [timeMs] is the completion instant). All of it has defaults, because
     * the callers that only render text (hydrate, load older, merge) must keep behaving exactly as before.
     */
    data class DiskMessage(
        val role: String,
        val text: String,
        val usage: DshUsage? = null,
        val timeMs: Long = 0L,
        val stepStartMs: Long = 0L,
        val model: String? = null,
    )

    /**
     * One reader run: a transcript window plus how many readable messages the session holds in total.
     *
     * Exists because a merge used to ask for the count and then for the page as two separate guest runs — two
     * proot+node boots for one file read. On a session store the harness rewrites constantly, that doubled the
     * cost of every watcher hit and is what turned a busy store into a fork storm.
     */
    data class TranscriptPage(val total: Int, val messages: List<DiskMessage>)

    suspend fun list(context: Context): List<DiskSession> = withContext(Dispatchers.IO) {
        val raw = run(context, "--list")
        val rows = runCatching { Json.parseToJsonElement(raw) as JsonArray }.getOrNull()
        if (rows == null) {
            Log.w(TAG, "the session list did not parse: ${raw.take(200)}")
            return@withContext emptyList()
        }
        rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.string("id") ?: return@mapNotNull null
            DiskSession(
                id = id,
                // A title the user set in the app outranks whatever the harness rebuilt from the log.
                title = effectiveTitle(DshMaintenance.customTitles(context)[id], row.string("title")),
                updatedAt = row["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                turns = row["turns"]?.jsonPrimitive?.intOrNull ?: 0,
                provider = row.string("provider")?.takeIf { it.isNotBlank() },
                model = row.string("model")?.takeIf { it.isNotBlank() },
                workspace = guestPathOf(row.string("workspace")),
                parentId = row.string("parent"),
            )
        }.sortedByDescending { it.updatedAt }
    }

    /**
     * The harness names a workspace folder after its path: `/root/chat` becomes `--root-chat--`, a space
     * becomes `~0020~`, and `/root` itself is `--root--`. This turns such a name back into a path.
     */
    private fun guestPathOf(folder: String?): String? {
        if (folder.isNullOrBlank()) return null
        var path = folder.removePrefix("--").removeSuffix("--").replace("~0020~", " ")
        if (path.isEmpty()) return null
        if (!path.startsWith("/")) path = "/$path"
        return path
    }

    /**
     * The raw event journal of one session, newest last: type, timestamp and a short text for message
     * events. Read-only and bounded — this is what a session-reading tool hands to a model.
     */
    suspend fun events(context: Context, sessionId: String, last: Int): JSONArray = withContext(Dispatchers.IO) {
        val raw = run(context, "--events", sessionId, last.coerceIn(1, 200).toString())
        val rows = runCatching { Json.parseToJsonElement(raw) as JsonArray }.getOrNull() ?: return@withContext JSONArray()
        val out = JSONArray()
        rows.forEach { row ->
            val obj = row as? JsonObject ?: return@forEach
            out.put(
                JSONObject()
                    .put("time", obj.string("time") ?: JSONObject.NULL)
                    .put("type", obj.string("type") ?: "?")
                    .put("text", obj.string("text") ?: JSONObject.NULL)
            )
        }
        out
    }

    /** The first visible user line of every session, for readable titles in the harness's own cache. */
    suspend fun titles(context: Context): Map<String, String> = withContext(Dispatchers.IO) {        val raw = run(context, "--titles")
        val rows = runCatching { Json.parseToJsonElement(raw) as JsonArray }.getOrNull() ?: return@withContext emptyMap()
        rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.string("id") ?: return@mapNotNull null
            val title = row.string("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            id to title
        }.toMap()
    }

    /**
     * The readable messages of one session, optionally a page of them.
     *
     * [limit] and [skip] are a window over the whole transcript, counted from the start. A long chat
     * is the normal case for an agent, so the chat can load the last page first and ask for older
     * pages as the user scrolls up instead of parsing the entire log every time.
     */
    suspend fun transcript(
        context: Context,
        sessionId: String,
        limit: Int = 0,
        skip: Int = 0,
    ): List<DiskMessage> = withContext(Dispatchers.IO) {
        val raw = if (limit > 0) {
            run(context, "--transcript", sessionId, limit.toString(), skip.coerceAtLeast(0).toString())
        } else {
            run(context, "--transcript", sessionId)
        }
        val rows = runCatching { Json.parseToJsonElement(raw) as JsonArray }.getOrNull()
        if (rows == null) {
            Log.w(TAG, "the transcript of $sessionId did not parse: ${raw.take(200)}")
            return@withContext emptyList()
        }
        rows.mapNotNull { element -> (element as? JsonObject)?.let { toDiskMessage(it) } }
    }

    /**
     * The stored transcript of one session together with its total, in a single reader run.
     *
     * [skip] is a window start counted from the beginning of the transcript; a negative value means "the last
     * [limit] messages", which is what the open chat wants. The total travels in the same answer, so a caller
     * that needs both (merge, hydrate) no longer pays for two proot boots.
     */
    suspend fun page(
        context: Context,
        sessionId: String,
        limit: Int = 0,
        skip: Int = -1,
    ): TranscriptPage = withContext(Dispatchers.IO) {
        val raw = run(
            context,
            "--page",
            sessionId,
            limit.coerceAtLeast(0).toString(),
            skip.toString(),
        )
        parsePage(raw)
    }

    /**
     * Reads one `--page` answer: `{ "total": n, "messages": [{role, text}, ...] }`.
     *
     * A throttled or failed read answers `[]`, which is not a page: it becomes "nothing new" rather than an
     * empty transcript that would look like a truncated chat.
     */
    internal fun parsePage(raw: String): TranscriptPage {
        val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return TranscriptPage(0, emptyList())
        val total = root["total"]?.jsonPrimitive?.intOrNull ?: 0
        val rows = root["messages"] as? JsonArray ?: return TranscriptPage(total, emptyList())
        val messages = rows.mapNotNull { element -> (element as? JsonObject)?.let { toDiskMessage(it) } }
        return TranscriptPage(total, messages)
    }

    /**
     * Appends the harness's own `session/title` event with `source: user`, which is what pins a
     * custom name: the projection cache is rebuilt from this log, so a cache-only edit reverts.
     */
    suspend fun rename(context: Context, sessionId: String, title: String): Boolean = withContext(Dispatchers.IO) {
        val clean = title.trim().take(200)
        if (clean.isEmpty()) return@withContext false
        val out = run(context, "--rename", sessionId, clean).trim()
        out == "ok"
    }

    /** A user title wins over the harness's rebuilt one; blank values count as absent. */
    internal fun effectiveTitle(userTitle: String?, reported: String?): String? =
        userTitle?.takeIf { it.isNotBlank() } ?: reported?.takeIf { it.isNotBlank() }

    /** How many readable messages the stored transcript has, without shipping its text. */
    suspend fun count(context: Context, sessionId: String): Int = withContext(Dispatchers.IO) {
        val raw = run(context, "--count", sessionId).trim()
        raw.toIntOrNull() ?: 0
    }

    /**
     * One row of a reader answer as a message. The usage object is the harness's own shape (camelCase, the
     * same names `DshProtocol` parses from the live stream); a row without it is still a message.
     */
    private fun toDiskMessage(row: JsonObject): DiskMessage? {
        val text = row.string("text").orEmpty()
        if (text.isBlank()) return null
        val usage = (row["usage"] as? JsonObject)?.let { u ->
            DshUsage(
                inputTokens = u.int("inputTokens"),
                outputTokens = u.int("outputTokens"),
                cacheReadTokens = u.int("cacheReadTokens"),
                cacheWriteTokens = u.int("cacheWriteTokens"),
                reasoningTokens = u.int("reasoningTokens"),
            )
        }
        return DiskMessage(
            role = row.string("role").orEmpty(),
            text = text,
            usage = usage,
            timeMs = row.long("time"),
            stepStartMs = row.long("stepStart"),
            model = row.string("model"),
        )
    }

    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0

    private fun JsonObject.long(key: String): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: 0L

    private fun JsonObject.string(key: String): String? =
        (this[key] ?: return null).jsonPrimitive.contentOrNull

    /**
     * Runs the reader in the guest. The script is rewritten only when its text changes, so an updated
     * app never keeps running an old copy, and a missing container simply answers nothing.
     */
    private fun run(context: Context, vararg args: String): String {
        val root = LocalEnvironmentManager.getUbuntuRootDir(context)
        val installed = File(root, SCRIPT_PATH.removePrefix("/"))
        // Compare the text, not the byte count: one non-ASCII character in the script makes the
        // two lengths differ forever, which rewrote the file on every call — including while a
        // reader started a moment earlier was still opening it.
        val installedText = runCatching { installed.takeIf { it.isFile }?.readText() }.getOrNull()
        if (installedText != SCRIPT) {
            runCatching {
                installed.parentFile?.mkdirs()
                // Written beside the target and renamed into place, so a reader that starts while
                // the script is being installed never opens half a file.
                val staging = File(installed.parentFile, "${installed.name}.new")
                staging.writeText(SCRIPT)
                if (!staging.renameTo(installed)) {
                    installed.writeText(SCRIPT)
                    staging.delete()
                }
                Log.i(TAG, "session reader installed in the container")
            }.onFailure { Log.w(TAG, "could not install the session reader: ${it.message}") }
        }
        if (!installed.isFile) return "[]"
        if (!readers.tryAcquire(READER_PERMIT_WAIT_MS, TimeUnit.MILLISECONDS)) {
            Log.w(TAG, "too many session readers in flight; skipping ${args.joinToString(" ")}")
            return "[]"
        }
        try {
            val command = listOf(DshGuestPaths.NODE_BIN_ADDRESSED, SCRIPT_PATH) + args
            val process = runCatching {
                LocalEnvironmentManager.startGuestProcess(
                    context = context,
                    guestArgv = command,
                    guestCwd = "/root",
                    environment = mapOf("DSH_HOME" to DshGuestPaths.DSH_HOME),
                )
            }.getOrElse {
                Log.w(TAG, "could not start the session reader: ${it.message}")
                return "[]"
            }
            // `Process` is not Closeable, so it is torn down by hand whatever happens.
            val proc = process
            return try {
                val output = StringBuilder()
                val reader = Thread {
                    runCatching {
                        proc.inputStream.bufferedReader().forEachLine { output.appendLine(it) }
                    }
                }.apply { isDaemon = true; start() }
                val errors = StringBuilder()
                val errorReader = Thread {
                    runCatching {
                        proc.errorStream.bufferedReader().forEachLine { line -> errors.appendLine(line) }
                    }
                }.apply { isDaemon = true; start() }
                val finished = process.waitFor(RUN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                if (!finished) {
                    Log.w(TAG, "the session reader timed out")
                    proc.destroyForcibly()
                }
                reader.join(2_000)
                errorReader.join(500)
                if (errors.isNotEmpty()) Log.i(TAG, "session reader said: ${errors.toString().trim().take(200)}")
                output.toString().trim().ifBlank { "[]" }
            } finally {
                proc.destroy()
            }
        } finally {
            readers.release()
        }
    }

    /**
     * The reader itself. `--list` prints the chats, `--transcript <id>` the readable messages of one:
     * titles and counters come from the projection cache, the messages from the compressed log.
     */
    private val SCRIPT = """
        const fs = require('fs'), path = require('path'), zlib = require('zlib');
        const HOME = process.env.DSH_HOME || '/root/.dsh';
        const mode = process.argv[2] || '--list';

        function textOf(content) {
          if (typeof content === 'string') return content;
          if (!Array.isArray(content)) return '';
          return content.filter(b => b && b.type === 'text').map(b => b.text || '').join('');
        }

        // A user record is what the harness received, not what the person typed: the app's hidden
        // context block, the harness's system reminders and its own notices are all stored as user
        // messages. Collapse the block back to its command, the way the chat already does, and drop
        // the records that leave nothing behind — otherwise a reopened chat fills with plumbing.
        const EXPANSION = /<antigem-expansion command="([^"]*)">[\s\S]*?<\/antigem-expansion>/g;
        const REMINDER = /<system-reminder>[\s\S]*?<\/system-reminder>/g;
        const NOTICE = /^(Time sampled while preparing turn|Browser time zone for this request|Elapsed since the preceding model-visible message|The user changed the approval policy)\b/;

        function unescapeAttr(value) {
          return value.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&');
        }

        function visibleUserText(text) {
          const collapsed = text.replace(EXPANSION, (m, command) => unescapeAttr(command)).replace(REMINDER, '');
          return collapsed.split('\n').filter(line => !NOTICE.test(line.trim())).join('\n').trim();
        }

        // The harness appends one zstd frame per write, so a session log is a chain of frames.
        // zstdDecompressSync stops after the first one, which is why a chat that looked empty
        // still held every message: only the session header frame was ever read. Walk the frame
        // magic instead and decode each frame in turn.
        function inflate(buffer) {
          const starts = [];
          for (let i = 0; i + 4 <= buffer.length; i++) {
            if (buffer[i] === 0x28 && buffer[i + 1] === 0xB5 && buffer[i + 2] === 0x2F && buffer[i + 3] === 0xFD) starts.push(i);
          }
          const out = [];
          for (let i = 0; i < starts.length; i++) {
            let end = i + 1 < starts.length ? starts[i + 1] : buffer.length;
            let j = i + 1, decoded = null;
            for (;;) {
              try { decoded = zlib.zstdDecompressSync(buffer.subarray(starts[i], end)); break; } catch (e) {}
              if (j >= starts.length) break;
              end = j + 1 < starts.length ? starts[j + 1] : buffer.length;
              j++;
            }
            if (!decoded) break;
            out.push(decoded);
            i = j - 1;
          }
          if (out.length) return Buffer.concat(out);
          try { return zlib.zstdDecompressSync(buffer); } catch (e) { return Buffer.alloc(0); }
        }

        function firstUserText(s) {
          if (!s || !s.log) return null;
          let buffer;
          try { buffer = fs.readFileSync(s.log); } catch (e) { return null; }
          if (s.log.endsWith('.zstd')) {
            try { buffer = inflate(buffer); } catch (e) { return null; }
          }
          for (const line of buffer.toString('utf8').split('\n')) {
            if (!line.trim()) continue;
            let entry;
            try { entry = JSON.parse(line); } catch (e) { continue; }
            const event = entry.event || entry;
            const type = event.type || event.kind;
            const data = event.data || {};
            if (type !== 'user/message') continue;
            const text = visibleUserText(textOf((data.message && data.message.content) || data.content));
            if (text) return text;
          }
          return null;
        }

        function sessions() {
          const out = [];
          let workspaces = [];
          try { workspaces = fs.readdirSync(path.join(HOME, 'sessions')); } catch (e) { return out; }
          for (const workspace of workspaces) {
            let ids = [];
            try { ids = fs.readdirSync(path.join(HOME, 'sessions', workspace)); } catch (e) { continue; }
            for (const id of ids) {
              if (id.startsWith('.')) continue;
              const dir = path.join(HOME, 'sessions', workspace, id);
              let stat;
              try { stat = fs.statSync(dir); } catch (e) { continue; }
              if (!stat.isDirectory()) continue;
              let log = null;
              try {
                const files = fs.readdirSync(dir).filter(f => /^session\..*\.jsonl(\.zstd)?$/.test(f)).sort();
                const last = files[files.length - 1];
                if (last) log = path.join(dir, last);
              } catch (e) {}
              out.push({ id: id, workspace: workspace, dir: dir, log: log, updatedAt: Math.round(stat.mtimeMs) });
            }
          }
          return out;
        }

        function projection(id) {
          try {
            const file = path.join(HOME, 'storages', 'session_projcache', 'sessions', id + '.json');
            return JSON.parse(fs.readFileSync(file, 'utf8')).record || null;
          } catch (e) { return null; }
        }

        function rows(id) {
          const record = projection(id);
          return (record && record.rows) || {};
        }

        // Both transcript modes read the log the same way: one message per user/assistant event, with the
        // app's hidden context block collapsed back to its command — otherwise a reopened chat fills with
        // plumbing. Kept in one place so --transcript and --page cannot drift apart.
        function readMessages(found) {
          const messages = [];
          if (!found || !found.log) return messages;
          let buffer;
          try { buffer = fs.readFileSync(found.log); } catch (e) { buffer = Buffer.alloc(0); }
          if (found.log.endsWith('.zstd')) {
            try { buffer = inflate(buffer); } catch (e) { buffer = Buffer.alloc(0); }
          }
          // The reply summary needs what the log already stores: the step's token accounting, the model that
          // answered and the times that bracket it. `step/start` is remembered here so the assistant record
          // that follows it can carry the request start, which is the only way to price a reply read from disk
          // (the harness stores no duration of its own).
          let stepStart = 0;
          for (const line of buffer.toString('utf8').split('\n')) {
            if (!line.trim()) continue;
            let entry;
            try { entry = JSON.parse(line); } catch (e) { continue; }
            const event = entry.event || entry;
            const type = event.type || event.kind;
            const data = event.data || {};
            const time = Number(entry.time || event.time || 0) || 0;
            if (type === 'step/start') {
              stepStart = time;
              continue;
            }
            if (type === 'user/message') {
              const text = visibleUserText(textOf((data.message && data.message.content) || data.content));
              if (text) messages.push({ role: 'user', text: text, time: time });
            } else if (type === 'assistant/message') {
              const text = textOf((data.message && data.message.content) || data.content);
              if (text.trim()) {
                const src = (data.message && data.message.source) || {};
                const u = data.usage || null;
                messages.push({
                  role: 'assistant',
                  text: text,
                  time: time,
                  stepStart: stepStart || 0,
                  model: src.model || null,
                  usage: u ? {
                    inputTokens: Number(u.inputTokens) || 0,
                    outputTokens: Number(u.outputTokens) || 0,
                    cacheReadTokens: Number(u.cacheReadTokens) || 0,
                    cacheWriteTokens: Number(u.cacheWriteTokens) || 0,
                    reasoningTokens: Number(u.reasoningTokens) || 0,
                  } : null
                });
                stepStart = 0;
              }
            }
          }
          return messages;
        }

        if (mode === '--titles') {
          const answer = [];
          for (const s of sessions()) {
            const first = firstUserText(s);
            if (first) answer.push({ id: s.id, title: first });
          }
          process.stdout.write(JSON.stringify(answer));
        } else if (mode === '--events') {
          // The raw event journal of one session, newest last: type, timestamp and a short text for
          // message events. This is what a session-reading tool hands to a model that may not run
          // bash or fetch the harness URL itself.
          const wanted = process.argv[3];
          const last = Math.max(1, Math.min(200, parseInt(process.argv[4] || '30', 10) || 30));
          const found = sessions().find(s => s.id === wanted);
          if (!found || !found.log) { process.stdout.write('[]'); }
          else {
            let buffer;
            try { buffer = fs.readFileSync(found.log); } catch (e) { buffer = Buffer.alloc(0); }
            if (found.log.endsWith('.zstd')) {
              try { buffer = inflate(buffer); } catch (e) { buffer = Buffer.alloc(0); }
            }
            const events = [];
            for (const line of buffer.toString('utf8').split('\n')) {
              if (!line.trim()) continue;
              let entry;
              try { entry = JSON.parse(line); } catch (e) { continue; }
              const event = entry.event || entry;
              const type = event.type || event.kind || entry.method || '?';
              const time = entry.time || entry.timestamp || event.time || event.timestamp || entry.sentAt || event.sentAt || '';
              let extra = '';
              if (type === 'assistant/message' || type === 'user/message') {
                const data = event.data || {};
                extra = visibleUserText(textOf((data.message && data.message.content) || data.content)).replace(/\s+/g, ' ').slice(0, 140);
              }
              events.push({ time: time || null, type: type, text: extra || null });
            }
            process.stdout.write(JSON.stringify(events.slice(-last)));
          }
        } else if (mode === '--list') {
          // A subagent chat carries its parent in the session header, the first line of the log.
          function parentOf(s) {
            try {
              let buffer = fs.readFileSync(s.log);
              if (s.log.endsWith('.zstd')) buffer = inflate(buffer);
              const first = buffer.toString('utf8').split('\n').find(l => l.trim());
              const entry = JSON.parse(first);
              const header = entry.header || entry;
              return header.parentSession || null;
            } catch (e) { return null; }
          }
          const answer = sessions().filter(s => s.log).map(s => {
            const r = rows(s.id);
            const title = r.title && r.title.val;
            const stats = (r.sessionStats && r.sessionStats.val) || {};
            const selection = (r.modelSelection && r.modelSelection.val) || {};
            const used = selection.lastUsed || {};
            return {
              id: s.id,
              workspace: s.workspace,
              updatedAt: s.updatedAt,
              title: typeof title === 'string' ? title : null,
              turns: stats.turns || 0,
              provider: used.provider || null,
              model: used.model || null,
              parent: parentOf(s)
            };
          });
          process.stdout.write(JSON.stringify(answer));
        } else if (mode === '--count') {
          const wanted = process.argv[3];
          const found = sessions().find(s => s.id === wanted);
          if (!found || !found.log) { process.stdout.write('0'); }
          else {
            let buffer;
            try { buffer = fs.readFileSync(found.log); } catch (e) { buffer = Buffer.alloc(0); }
            if (found.log.endsWith('.zstd')) {
              try { buffer = inflate(buffer); } catch (e) { buffer = Buffer.alloc(0); }
            }
            let total = 0;
            for (const line of buffer.toString('utf8').split('\n')) {
              if (!line.trim()) continue;
              let entry;
              try { entry = JSON.parse(line); } catch (e) { continue; }
              const event = entry.event || entry;
              const type = event.type || event.kind;
              const data = event.data || {};
              if (type === 'user/message') {
                if (visibleUserText(textOf((data.message && data.message.content) || data.content))) total++;
              } else if (type === 'assistant/message') {
                if (textOf((data.message && data.message.content) || data.content).trim()) total++;
              }
            }
            process.stdout.write(String(total));
          }
        } else if (mode === '--rename') {
          const wanted = process.argv[3];
          const title = (process.argv[4] || '').trim();
          const found = sessions().find(s => s.id === wanted);
          if (!found || !found.log || !title) { process.stdout.write('no'); }
          else {
            let buffer;
            try { buffer = fs.readFileSync(found.log); } catch (e) { buffer = Buffer.alloc(0); }
            if (found.log.endsWith('.zstd')) {
              try { buffer = inflate(buffer); } catch (e) { buffer = Buffer.alloc(0); }
            }
            const lines = buffer.toString('utf8').split('\n').filter(l => l.trim());
            let lastSeq = -1;
            for (const line of lines) {
              try {
                const entry = JSON.parse(line);
                if (typeof entry.seq === 'number' && entry.seq > lastSeq) lastSeq = entry.seq;
              } catch (e) {}
            }
            const event = {
              type: 'session/title',
              seq: lastSeq + 1,
              time: Date.now(),
              data: { title, messageSeqs: [], source: { kind: 'user' } }
            };
            const next = lines.concat([JSON.stringify(event)]).join('\n') + '\n';
            const image = zlib.zstdCompressSync(Buffer.from(next, 'utf8'));
            try {
              const staging = found.log + '.rename';
              fs.writeFileSync(staging, image);
              fs.renameSync(staging, found.log);
              process.stdout.write('ok');
            } catch (e) { process.stdout.write('no'); }
          }
        } else if (mode === '--transcript') {
          const wanted = process.argv[3];
          const limit = Math.max(0, parseInt(process.argv[4] || '0', 10) || 0);
          const skip = Math.max(0, parseInt(process.argv[5] || '0', 10) || 0);
          const messages = readMessages(sessions().find(s => s.id === wanted));
          const window = limit > 0 ? messages.slice(skip, skip + limit) : messages;
          process.stdout.write(JSON.stringify(window));
        } else if (mode === '--page') {
          // The chat's merge wants the tail page and the total from one run. Asking twice was two proot+node
          // boots per watcher hit, and the store is rewritten while the harness works, so that was the storm.
          const wanted = process.argv[3];
          const limit = Math.max(0, parseInt(process.argv[4] || '0', 10) || 0);
          const skip = parseInt(process.argv[5] || '-1', 10);
          const messages = readMessages(sessions().find(s => s.id === wanted));
          const window = limit > 0
            ? (skip < 0 ? messages.slice(Math.max(0, messages.length - limit)) : messages.slice(skip, skip + limit))
            : messages;
          process.stdout.write(JSON.stringify({ total: messages.length, messages: window }));
        }
    """.trimIndent()
}

/**
 * The reply summary a stored assistant record carries, when the harness recorded one.
 *
 * A record that reports no accounting (an older harness, an adapter that sends none) answers null instead of a row
 * of zeroes. The duration is the time between the bracketing `step/start` and the completion instant: the harness
 * stores timestamps, never a duration.
 */
internal fun DshDiskSessions.DiskMessage.tokenUsageOrNull(): TokenUsage? {
    val step = usage ?: return null
    val total = step.inputTokens + step.outputTokens + step.cacheReadTokens + step.cacheWriteTokens
    if (total <= 0) return null
    return TokenUsage(
        promptTokens = step.inputTokens,
        outputTokens = step.outputTokens,
        cachedTokens = step.cacheReadTokens,
        cacheCreationTokens = step.cacheWriteTokens,
        totalTokens = total,
        durationMs = if (stepStartMs > 0 && timeMs > stepStartMs) timeMs - stepStartMs else 0L,
        model = model,
    )
}
