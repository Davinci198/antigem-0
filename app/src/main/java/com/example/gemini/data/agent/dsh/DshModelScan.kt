package com.example.gemini.data.agent.dsh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Asks every model of a provider whether it actually answers, the way Mobile-Harness' model scan does.
 *
 * DSH lists a provider's models from its `/models` endpoint, and a listed id is not a working model: a retired
 * free model stays listed, a key can be out of credit, a model can be slow enough to time out. The scan sends one
 * tiny chat completion per model and reports what came back, so the picker can show "working" and "broken" instead
 * of a list of guesses.
 *
 * Only chat protocols are probed. An Anthropic or Gemini endpoint needs a different body and path, and guessing one
 * would report a failure that is not the model's.
 */
object DshModelScan {

    /** One probe's outcome. [status] is the HTTP code, 0 when the request never got an answer. */
    data class Verdict(
        val ok: Boolean,
        val status: Int,
        val latencyMs: Long,
        val error: String = "",
    )

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    /** True when a chat completion can prove this route; the other wire protocols need their own probe. */
    fun probeable(api: String): Boolean =
        api.isBlank() || api == "openai-completions" || api == "openai-responses"

    /**
     * Probes [models] against [baseUrl] and reports each verdict as it arrives.
     *
     * The concurrency is deliberately low: a provider that throttles answers 429 for every probe after the first
     * few, and a scan that marks a whole catalogue "broken" because it probed too hard is worse than a slow one.
     */
    suspend fun scan(
        baseUrl: String,
        apiKey: String,
        api: String,
        models: List<String>,
        concurrency: Int = 4,
        onVerdict: suspend (String, Verdict) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (models.isEmpty()) return@withContext
        val base = baseUrl.trim().trimEnd('/')
        if (base.isEmpty() || !base.startsWith("http")) {
            models.forEach { onVerdict(it, Verdict(false, 0, 0, "no endpoint for this provider")) }
            return@withContext
        }
        if (!probeable(api)) {
            models.forEach { onVerdict(it, Verdict(false, 0, 0, "endpoint speaks $api; only OpenAI-compatible routes can be probed")) }
            return@withContext
        }
        val limit = Semaphore(concurrency.coerceIn(1, 6))
        coroutineScope {
            models.map { model ->
                async { limit.withPermit { onVerdict(model, probe(base, apiKey, api, model)) } }
            }.awaitAll()
        }
    }

    private suspend fun probe(base: String, apiKey: String, api: String, model: String): Verdict {
        val responses = api == "openai-responses"
        val path = if (responses) "/responses" else "/chat/completions"
        // The same probe body Mobile-Harness uses: some gateways reject max_tokens <= 2, and the
        // Responses API wants typed input blocks rather than a plain string.
        val payload = JSONObject().apply {
            put("model", model)
            if (responses) {
                put(
                    "input",
                    JSONArray().put(
                        JSONObject().put("role", "user").put(
                            "content",
                            JSONArray().put(
                                JSONObject().put("type", "input_text").put("text", "Reply OK"),
                            ),
                        ),
                    ),
                )
            } else {
                put("max_tokens", 16)
                put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", "Reply OK")),
                )
            }
        }.toString()
        var last = Verdict(false, 0, 0, "no attempt")
        for (attempt in 1..2) {
            val started = System.currentTimeMillis()
            val request = Request.Builder()
                .url(base + path)
                .post(payload.toRequestBody(jsonType))
                .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer ${apiKey.trim()}") }
                .build()
            val verdict = runCatching { client.newCall(request).execute() }.fold(
                onSuccess = { response ->
                    val body = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                    val elapsed = System.currentTimeMillis() - started
                    response.use { classify(response.code, body, null, elapsed) }
                },
                onFailure = { error ->
                    val elapsed = System.currentTimeMillis() - started
                    Verdict(false, 0, elapsed, (error.message ?: error::class.simpleName.orEmpty()).take(160))
                },
            )
            last = verdict
            // A throttle says nothing about the model: one retry, then report what came back.
            if (verdict.ok || verdict.status != 429 || attempt == 2) return verdict
            delay(1_200)
        }
        return last
    }

    private fun classify(code: Int, body: String, error: String?, elapsedMs: Long): Verdict = when {
        code in 200..299 -> Verdict(true, code, elapsedMs)
        code == 401 || code == 403 -> Verdict(false, code, elapsedMs, "the provider rejected the key")
        code == 402 -> Verdict(false, code, elapsedMs, "insufficient credits")
        code == 429 -> Verdict(false, code, elapsedMs, "rate limited")
        else -> {
            val detail = runCatching {
                val json = JSONObject(body)
                json.optJSONObject("error")?.optString("message")
                    ?: json.optString("error")
                    ?: json.optString("message")
            }.getOrNull()?.takeIf { it.isNotBlank() }
            Verdict(false, code, elapsedMs, (detail ?: error ?: "HTTP $code").take(160))
        }
    }
}
