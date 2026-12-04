package com.example.gemini.data.agent.dsh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Answers the one question the settings screen cannot: does this endpoint and key actually work?
 *
 * DSH stores the route and only complains on the first turn, which is a slow way to find a typo in a
 * base URL. This asks the provider's own `/models` endpoint, the same request DSH's own UI makes.
 * Only OpenAI-compatible routes are probed: an Anthropic or Gemini base needs a different path, and a
 * wrong guess would report a failure that is not one.
 */
object DshProviderProbe {

    data class Result(
        val ok: Boolean,
        val status: Int,
        val latencyMs: Long,
        val modelCount: Int,
        val error: String? = null,
        /** Model id to its context window, when the provider publishes one. */
        val models: Map<String, Int> = emptyMap(),
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun test(baseUrl: String, apiKey: String): Result = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty() || !base.startsWith("http")) {
            return@withContext Result(false, 0, 0, 0, "Base URL must start with http")
        }
        val started = System.currentTimeMillis()
        val request = Request.Builder()
            .url("$base/models")
            .get()
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer ${apiKey.trim()}") }
            .build()
        runCatching { client.newCall(request).execute() }.fold(
            onSuccess = { response ->
                val body = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                val latency = System.currentTimeMillis() - started
                response.use {
                    if (!response.isSuccessful) {
                        return@withContext Result(
                            false,
                            response.code,
                            latency,
                            0,
                            body.take(200).ifBlank { response.message },
                        )
                    }
                    val (count, windows) = runCatching {
                        val json = JSONObject(body)
                        val array = json.optJSONArray("data") ?: json.optJSONArray("models")
                        val length = array?.length() ?: 0
                        val found = mutableMapOf<String, Int>()
                        for (i in 0 until length) {
                            val row = array?.optJSONObject(i) ?: continue
                            val id = row.optString("id").takeIf { it.isNotBlank() } ?: continue
                            val window = row.optInt("context_length")
                                .takeIf { it > 0 }
                                ?: row.optInt("context_window").takeIf { it > 0 }
                                ?: row.optJSONObject("limits")?.optInt("context")?.takeIf { it > 0 }
                                ?: continue
                            found[id] = window
                        }
                        length to found
                    }.getOrDefault(0 to emptyMap<String, Int>())
                    Result(true, response.code, latency, count, models = windows)
                }
            },
            onFailure = { error ->
                Result(false, 0, System.currentTimeMillis() - started, 0, error.message ?: error::class.simpleName)
            },
        )
    }
}
