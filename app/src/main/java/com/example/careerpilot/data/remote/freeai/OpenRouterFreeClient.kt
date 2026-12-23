package com.example.careerpilot.data.remote.freeai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Explicit session opt-in. No bundled key, paid fallback, redirects or automatic retry. */
object OpenRouterFreeClient {
    const val MODEL = "meta-llama/llama-3.3-70b-instruct:free"
    private const val URL = "https://openrouter.ai/api/v1/chat/completions"
    @Volatile private var sessionKey = ""
    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()

    fun configureSession(key: String): Boolean {
        val normalized = key.trim()
        if (normalized.isEmpty() || normalized.length > 512 || normalized.any { it.isWhitespace() || it.isISOControl() }) return false
        sessionKey = normalized
        _enabled.value = true
        return true
    }

    fun clearSession() {
        sessionKey = ""
        _enabled.value = false
    }

    fun hasValidApiKey(): Boolean = sessionKey.isNotBlank()

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).build()
    }

    internal fun requestBody(prompt: String, systemPrompt: String?): String {
        val messages = JSONArray()
        if (!systemPrompt.isNullOrBlank()) messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        val provider = JSONObject().put("allow_fallbacks", false).put("data_collection", "deny")
            .put("max_price", JSONObject().put("prompt", 0).put("completion", 0))
        return JSONObject().put("model", MODEL).put("messages", messages)
            .put("provider", provider).put("max_tokens", 1200).put("temperature", 0.2)
            .put("stream", false).toString()
    }

    suspend fun generateText(prompt: String, systemPrompt: String? = null): String? = withContext(Dispatchers.IO) {
        val key = sessionKey
        if (key.isBlank() || prompt.isBlank() || prompt.length > 32000 || (systemPrompt?.length ?: 0) > 8000) return@withContext null
        try {
            val request = Request.Builder().url(URL)
                .header("Authorization", "Bearer $key")
                .post(requestBody(prompt, systemPrompt).toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val source = response.body?.source() ?: return@withContext null
                if (source.request(262145L)) return@withContext null
                val choice = JSONObject(source.readUtf8()).optJSONArray("choices")?.optJSONObject(0)
                (choice?.optJSONObject("message")?.opt("content") as? String)?.trim()?.takeIf { it.isNotBlank() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
