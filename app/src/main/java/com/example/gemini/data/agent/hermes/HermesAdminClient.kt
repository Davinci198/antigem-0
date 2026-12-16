package com.example.gemini.data.agent.hermes

import android.util.Log
import com.example.gemini.data.preferences.AuthPreferences
import com.example.gemini.data.remote.AgyBridgeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** One model of a Hermes provider, as the bridge lists it. */
data class HermesProviderModel(
    val id: String,
    val name: String = "",
    val contextLength: Long = 0,
    val maxOutputTokens: Long = 0,
)

/**
 * One provider of Hermes' own store (~/.hermes/antigem_providers.json).
 *
 * The key never comes back from the bridge; [apiKeyHint] is its last four characters. The editor
 * sends a new key only when the field is not blank, so an edit that does not touch it keeps the
 * saved one.
 */
data class HermesProvider(
    val id: String = "",
    val name: String = "",
    val baseUrl: String = "",
    val apiKeyHint: String = "",
    val modelsUrl: String = "",
    val openaiStyle: Boolean = false,
    val defaultContext: Long = 0,
    val defaultMaxOutput: Long = 0,
    val models: List<HermesProviderModel> = emptyList(),
) {
    /** The row's model ids, used by the editor's text area. */
    val modelsText: String
        get() = models.joinToString("\n") { m -> if (m.name.isBlank() || m.name == m.id) m.id else "${m.id} | ${m.name}" }
}

/** One memory file under Hermes' memories directory. */
data class HermesMemoryFile(val name: String, val size: Long, val modified: Long)

/** The memory page: the directory, its files, and the content of the selected one. */
data class HermesMemory(
    val dir: String,
    val files: List<HermesMemoryFile>,
    val file: String,
    val content: String,
)

/**
 * Hermes' own administration endpoints: its provider store and its memory files.
 *
 * These calls are deliberately separate from the Claude client, because the two agents keep
 * independent settings now: nothing edited here reaches ~/.claude, and nothing edited in the
 * Claude pages reaches Hermes.
 */
object HermesAdminClient {
    private const val TAG = "HermesAdminClient"

    private val client: OkHttpClient by lazy {
        AgyBridgeService.instance.client.newBuilder()
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    private val jsonMedia = "application/json".toMediaType()

    private fun url(path: String) =
        AuthPreferences.currentBridgeHttpUrl.trimEnd('/') + "/api/hermes" + path

    // ── providers ────────────────────────────────────────────────────────────

    suspend fun providers(): Result<List<HermesProvider>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(get("/providers"))
            val array = json.optJSONArray("providers") ?: JSONArray()
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.toProvider() }
                .sortedBy { it.name.lowercase() }
        }.onFailure { Log.w(TAG, "providers failed: ${it.message}") }
    }

    /** Creates or updates a row; [apiKey] blank keeps the saved key. */
    suspend fun saveProvider(provider: HermesProvider, apiKey: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("id", provider.id)
                    .put("name", provider.name)
                    .put("base_url", provider.baseUrl)
                    .put("models_url", provider.modelsUrl)
                    .put("openai_style", provider.openaiStyle)
                    .put("default_context", provider.defaultContext)
                    .put("default_max_output", provider.defaultMaxOutput)
                if (apiKey.isNotBlank()) body.put("api_key", apiKey.trim())
                val models = JSONArray()
                provider.models.forEach { m ->
                    models.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("name", m.name)
                            .put("context_length", m.contextLength)
                            .put("max_output_tokens", m.maxOutputTokens)
                    )
                }
                body.put("models", models)
                val json = JSONObject(post("/providers", body.toString()))
                if (!json.optBoolean("success", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "the bridge refused the provider" })
                }
            }.onFailure { Log.w(TAG, "save provider failed: ${it.message}") }
        }

    suspend fun deleteProvider(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(delete("/providers/" + URLEncoder.encode(id, "UTF-8")))
            if (!json.optBoolean("success", false)) {
                throw IllegalStateException(json.optString("error").ifBlank { "the bridge refused to delete the provider" })
            }
        }.onFailure { Log.w(TAG, "delete provider failed: ${it.message}") }
    }

    // ── memory ───────────────────────────────────────────────────────────────

    /** Reads the directory listing and one file's content (MEMORY.md when [file] is null). */
    suspend fun memory(file: String? = null): Result<HermesMemory> = withContext(Dispatchers.IO) {
        runCatching {
            val path = if (file.isNullOrBlank()) "/memory" else "/memory?file=" + URLEncoder.encode(file, "UTF-8")
            val json = JSONObject(get(path))
            val array = json.optJSONArray("files") ?: JSONArray()
            val files = (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { f ->
                    HermesMemoryFile(
                        name = f.optString("name"),
                        size = f.optLong("size"),
                        modified = f.optLong("modified"),
                    )
                }
            }
            HermesMemory(
                dir = json.optString("dir"),
                files = files,
                file = json.optString("file"),
                content = json.optString("content"),
            )
        }.onFailure { Log.w(TAG, "memory read failed: ${it.message}") }
    }

    suspend fun saveMemory(file: String, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("file", file).put("content", content)
            val json = JSONObject(put("/memory", body.toString()))
            if (!json.optBoolean("success", false)) {
                throw IllegalStateException(json.optString("error").ifBlank { "the bridge refused the write" })
            }
        }.onFailure { Log.w(TAG, "memory write failed: ${it.message}") }
    }

    // ── transport ────────────────────────────────────────────────────────────

    private fun get(path: String): String = execute(Request.Builder().url(url(path)).get().build())

    private fun post(path: String, json: String): String =
        execute(Request.Builder().url(url(path)).post(json.toRequestBody(jsonMedia)).build())

    private fun put(path: String, json: String): String =
        execute(Request.Builder().url(url(path)).put(json.toRequestBody(jsonMedia)).build())

    private fun delete(path: String): String =
        execute(Request.Builder().url(url(path)).delete().build())

    private fun execute(request: Request): String =
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(errorFrom(body, response.code))
            body
        }

    /** The bridge's own message when it has one, so the screen never shows a bare status code. */
    private fun errorFrom(body: String, code: Int): String {
        val parsed = runCatching { JSONObject(body).optString("error") }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    }

    private fun JSONObject.toProvider() = HermesProvider(
        id = optString("id"),
        name = optString("name"),
        baseUrl = optString("base_url"),
        apiKeyHint = optString("api_key_hint"),
        modelsUrl = optString("models_url"),
        openaiStyle = optBoolean("openai_style", false),
        defaultContext = optLong("default_context"),
        defaultMaxOutput = optLong("default_max_output"),
        models = (optJSONArray("models") ?: JSONArray()).let { array ->
            (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { m ->
                    HermesProviderModel(
                        id = m.optString("id"),
                        name = m.optString("name"),
                        contextLength = m.optLong("context_length"),
                        maxOutputTokens = m.optLong("max_output_tokens"),
                    )
                }
            }
        },
    )
}
