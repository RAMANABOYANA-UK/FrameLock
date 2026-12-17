package com.framelock.app.data

import com.framelock.app.BuildConfig
import com.framelock.core.continuity.ScriptModelTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Cloud script parser transport over HTTPS proxy.
 *
 * Security model:
 * - No LLM API key exists in the app or APK.
 * - Sends script text ONLY; video footage is never transmitted.
 * - Sends X-FrameLock-Token (casual abuse deterrent; real enforcement is proxy quota + WAF rate limit).
 * - Without FRAMELOCK_SCRIPT_PROXY_URL configured, throws so ScriptParser falls back offline.
 */
class OkHttpScriptTransport(
    private val proxyUrl: String = BuildConfig.SCRIPT_PROXY_URL,
    private val appToken: String = BuildConfig.APP_TOKEN,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS) // the UI never waits longer than this per attempt
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) : ScriptModelTransport {

    override suspend fun completeJson(systemPrompt: String, userPrompt: String): String =
        withContext(Dispatchers.IO) {
            if (proxyUrl.isBlank()) {
                error("FRAMELOCK_SCRIPT_PROXY_URL is not configured.")
            }
            callProxy(proxyUrl, appToken, systemPrompt, userPrompt)
        }

    private fun callProxy(
        url: String,
        token: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        require(url.startsWith("https://")) { "Proxy URL must be https" }
        val payload = buildJsonObject {
            put("systemPrompt", JsonPrimitive(systemPrompt))
            put("userPrompt", JsonPrimitive(userPrompt))
        }.toString()
        val request = Request.Builder()
            .url(url)
            .header("X-FrameLock-Token", token)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("Proxy returned HTTP ${response.code}")
            val element = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val inner = (element as? JsonObject)?.get("json")?.jsonPrimitive?.contentOrNull
            return inner ?: body
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
