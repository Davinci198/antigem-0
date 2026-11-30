package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Talks to the running page harness over its Remote API.
 *
 * Why: `dsh web` is the writer of the session it shows. A turn submitted here runs in that
 * process, so the open page renders it live - no harness restart, no fresh WebView, no boot.
 * The chat's own SDK process must be closed first: the harness allows one writer per session.
 *
 * Auth: the harness accepts the browser cookie it would have set itself, signed with the
 * secret it persists in `<home>/.dsh/.credentials.yaml` (`client-connection/browser-session`).
 * Minting it avoids depending on the `?token=` line printed on stdout, and avoids the
 * `/connect` peer entirely (this cookie is the shared browser peer, which is the page's own).
 */
object DshWebBridge {

    private const val TAG = "DshWebBridge"
    private const val COOKIE_PREFIX = "dsh-auth-"
    private const val COOKIE_VERSION = 1
    private const val COOKIE_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * Sends one prompt to [sessionId] through the page harness at [baseUrl].
     *
     * Returns true only when the harness answered `accepted`. A false must be treated as
     * "not admitted": the caller may fall back to the SDK path without duplicating a turn.
     */
    suspend fun prompt(context: Context, baseUrl: String, sessionId: String, text: String): Boolean =
        withContext(Dispatchers.IO) {
            val origin = runCatching { URL(baseUrl) }.getOrNull() ?: return@withContext false
            val authority = "${origin.host}:${origin.port}"
            val cookie = cookieFor(context, authority) ?: run {
                Log.w(TAG, "no signing secret for $authority; cannot mint the harness cookie")
                return@withContext false
            }
            val requestId = UUID.randomUUID().toString()
            val rpcId = UUID.randomUUID().toString()
            val body = JSONObject()
                .put("type", "client-request")
                .put("rpcId", rpcId)
                .put("method", "session/prompt")
                .put(
                    "payload",
                    JSONObject().put(
                        "args",
                        JSONObject().put(
                            "request",
                            JSONObject()
                                .put("requestId", requestId)
                                .put("sessionId", sessionId)
                                .put("mode", "queue")
                                .put(
                                    "content",
                                    JSONArray().put(JSONObject().put("type", "text").put("text", text)),
                                ),
                        ),
                    ),
                )

            val connection = runCatching {
                (URL("http://$authority/api/session/prompt").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("content-type", "application/json")
                    setRequestProperty("cookie", cookie)
                }
            }.getOrNull() ?: return@withContext false

            var written = false
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                // From here on the harness may already have queued the prompt: a failure below must not be
                // reported as "not admitted", or the caller runs the same turn again on the SDK path and the
                // user gets two answers (and two sets of tool calls).
                written = true
                val status = connection.responseCode
                val payload = (if (status in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                // Parse the envelope instead of matching a substring: a pretty-printed body, or the word
                // "accepted" inside a message, would otherwise decide the shape of the turn.
                val accepted = status in 200..299 && runCatching {
                    JSONObject(payload).getJSONObject("result").getJSONObject("value").optBoolean("accepted")
                }.getOrDefault(false)
                Log.i(TAG, "web prompt for $sessionId: HTTP $status accepted=$accepted")
                accepted
            } catch (error: Exception) {
                // A refused connection never reached the harness, so the SDK path is safe. Anything that
                // happened after the bytes went out is treated as admitted: a duplicate turn is worse than a
                // turn the page answers without the chat showing it.
                val reached = written
                Log.w(TAG, "web prompt failed after ${if (reached) "sending" else "connecting"}: ${error.message}")
                reached
            } finally {
                runCatching { connection.disconnect() }
            }
        }

    /**
     * Builds the `dsh-auth-<b64url(sha256(authority))>` cookie the harness itself would set.
     *
     * The payload is version 1 (`{version, authority, issuedAt, expiresAt}`), signed
     * HMAC-SHA256 over the encoded payload with the persisted secret - the format
     * `browser-auth.ts` validates. Null when the credential record cannot be read.
     */
    fun cookieFor(context: Context, authority: String): String? {
        val secret = secret(context) ?: return null
        val issuedAt = System.currentTimeMillis()
        val payload = JSONObject()
            .put("version", COOKIE_VERSION)
            .put("authority", authority)
            .put("issuedAt", issuedAt)
            .put("expiresAt", issuedAt + COOKIE_MAX_AGE_MS)
            .toString()
        val encoded = base64Url(payload.toByteArray())
        val signature = hmac(secret, encoded.toByteArray())
        val name = COOKIE_PREFIX + base64Url(sha256(authority.toByteArray()))
        return "$name=v$COOKIE_VERSION.$encoded.${base64Url(signature)}"
    }

    /** Reads `client-connection/browser-session`'s secret out of the persisted credential file. */
    private fun secret(context: Context): ByteArray? = runCatching {
        val rootfs = com.example.gemini.data.local.LocalEnvironmentManager.getUbuntuRootDir(context)
        val file = File(rootfs, "root/.dsh/.credentials.yaml")
        if (!file.isFile) return null
        val text = file.readText()
        val at = text.indexOf("client-connection/browser-session:")
        if (at < 0) return null
        // The record is a small YAML block; the secret is the only base64url value in it.
        val block = text.substring(at, minOf(text.length, at + 400))
        val match = Regex("secret:\\s*([A-Za-z0-9_-]+)").find(block) ?: return null
        Base64.getUrlDecoder().decode(match.groupValues[1])
    }.getOrNull()

    private fun hmac(key: ByteArray, body: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(body)
        }

    private fun sha256(body: ByteArray): ByteArray =
        java.security.MessageDigest.getInstance("SHA-256").digest(body)

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
