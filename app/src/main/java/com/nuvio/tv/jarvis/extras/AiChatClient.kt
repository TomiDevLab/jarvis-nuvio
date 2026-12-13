package com.nuvio.tv.jarvis.extras

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * BYO-AI chat client. Sends only the prompt the user typed, only to the
 * provider the user picked, only with their own key and recorded consent.
 * No personal data, no telemetry, key never logged.
 */
object AiChatClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = "application/json".toMediaType()

    sealed interface Result {
        data class Ok(val text: String) : Result
        data class Error(val message: String) : Result
    }

    suspend fun ask(context: Context, prompt: String): Result = withContext(Dispatchers.IO) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return@withContext Result.Error("empty")
        if (!AiAssistantStore.hasConsent(context)) return@withContext Result.Error("consent")
        val key = AiAssistantStore.readKey(context)
            ?: return@withContext Result.Error("no_key")
        runCatching {
            when (AiAssistantStore.provider(context)) {
                AiProvider.OPENAI -> openAiCompatible(
                    "https://api.openai.com/v1/chat/completions", key, "gpt-4o-mini", clean
                )
                AiProvider.OPENROUTER -> openAiCompatible(
                    "https://openrouter.ai/api/v1/chat/completions", key,
                    "openai/gpt-4o-mini", clean
                )
                AiProvider.ANTHROPIC -> anthropic(key, clean)
                AiProvider.GEMINI -> gemini(key, clean)
                AiProvider.CUSTOM -> Result.Error("custom_unsupported")
            }
        }.getOrElse { Result.Error(it.message ?: "network") }
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val builder = Request.Builder().url(url).post(body.toString().toRequestBody(json))
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return JSONObject(text)
        }
    }

    private fun openAiCompatible(url: String, key: String, model: String, prompt: String): Result {
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt)
                )
            )
        val out = post(url, body, mapOf("Authorization" to "Bearer $key"))
        val text = out.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content").orEmpty()
        return if (text.isBlank()) Result.Error("empty_reply") else Result.Ok(text)
    }

    private fun anthropic(key: String, prompt: String): Result {
        val body = JSONObject()
            .put("model", "claude-3-5-haiku-latest")
            .put("max_tokens", 1024)
            .put(
                "messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", prompt)
                )
            )
        val out = post(
            "https://api.anthropic.com/v1/messages", body,
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        )
        val text = out.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        return if (text.isBlank()) Result.Error("empty_reply") else Result.Ok(text)
    }

    private fun gemini(key: String, prompt: String): Result {
        val body = JSONObject().put(
            "contents", JSONArray().put(
                JSONObject().put(
                    "parts", JSONArray().put(JSONObject().put("text", prompt))
                )
            )
        )
        val out = post(
            "https://generativelanguage.googleapis.com/v1beta/models/" +
                "gemini-2.0-flash:generateContent?key=$key",
            body, emptyMap()
        )
        val text = out.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
            ?.optJSONObject(0)?.optString("text").orEmpty()
        return if (text.isBlank()) Result.Error("empty_reply") else Result.Ok(text)
    }
}
