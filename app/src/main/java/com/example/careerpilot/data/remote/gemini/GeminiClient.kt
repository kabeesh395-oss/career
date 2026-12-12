package com.example.careerpilot.data.remote.gemini

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Header
import java.util.concurrent.TimeUnit

data class GeminiConnectivityResult(val configured:Boolean,val reachable:Boolean,val model:String,val latencyMs:Long?,val message:String)

interface GeminiApiService {
    @POST("v1beta/models/gemini-2.5-flash:generateContent")
    suspend fun generateContent(
        @Header("x-goog-api-key") apiKey: String,
        @Body request: GeminiGenerateRequest
    ): Response<GeminiGenerateResponse>
}

object GeminiClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"
    private const val MODEL_NAME = "gemini-2.5-flash"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            // Never log request URLs or headers for Gemini calls; API keys must not enter logs.
            level = HttpLoggingInterceptor.Level.NONE
        }
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    val service: GeminiApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GeminiApiService::class.java)
    }

    private var customApiKey: String = ""

    fun setCustomApiKey(key: String) {
        customApiKey = key.trim()
    }

    fun getApiKey(): String {
        if (customApiKey.isNotBlank()) {
            return customApiKey
        }
        // Never bundle a provider API key in the APK. The saved user-owned key is decrypted
        // by the preferences layer and held only in memory for the duration of app use.
        return ""
    }

    fun hasValidApiKey(): Boolean {
        val key = getApiKey()
        return key.isNotBlank() && key != "YOUR_GEMINI_API_KEY_HERE"
    }

    internal fun isValidConnectivityResponse(raw: String): Boolean {
        val cleaned = raw.trim()
            .replace(Regex("^```(?:json)?\\s*|\\s*```$"), "")
            .trim()
        return runCatching {
            json.parseToJsonElement(cleaned).jsonObject["status"]?.jsonPrimitive?.content == "ok"
        }.getOrDefault(false)
    }

    suspend fun verifyConnectivity(): GeminiConnectivityResult {
        if (!hasValidApiKey()) return GeminiConnectivityResult(false, false, MODEL_NAME, null, "No Gemini API key is configured on this device.")
        val startedAt = System.currentTimeMillis()
        val raw = generateText(
            prompt = "Return exactly this JSON object: {\"status\":\"ok\"}",
            systemPrompt = "Connectivity probe only. Return the JSON object {\"status\":\"ok\"} and no other content."
        )
        val reachable = raw?.let(::isValidConnectivityResponse) ?: false
        return GeminiConnectivityResult(
            configured = true,
            reachable = reachable,
            model = MODEL_NAME,
            latencyMs = System.currentTimeMillis() - startedAt,
            message = if (reachable) "Gemini connection verified." else "Gemini key is saved, but the provider did not return a valid connectivity response. Check the key, model access, network and quota."
        )
    }

    suspend fun generateText(prompt: String, systemPrompt: String? = null): String? = withContext(Dispatchers.IO) {
        if (!hasValidApiKey()) return@withContext null
        try {
            val request = GeminiGenerateRequest(
                contents = listOf(
                    GeminiContent(
                        role = "user",
                        parts = listOf(GeminiPart(text = prompt))
                    )
                ),
                systemInstruction = if (systemPrompt != null) {
                    GeminiContent(parts = listOf(GeminiPart(text = systemPrompt)))
                } else null,
                generationConfig = GeminiGenerationConfig(
                    temperature = 0.4f,
                    maxOutputTokens = 2048
                )
            )
            var response: Response<GeminiGenerateResponse>? = null
            for (attempt in 0..2) {
                response = service.generateContent(getApiKey(), request)
                val code = response?.code() ?: 0
                if (response?.isSuccessful == true || code !in setOf(429, 500, 502, 503, 504) || attempt == 2) break
                delay(400L * (1 shl attempt))
            }
            val completed = response ?: return@withContext null
            if (!completed.isSuccessful) {
                Log.w("GeminiClient", "Gemini request failed with HTTP ${completed.code()}; response body omitted.")
                return@withContext null
            }
            val body = completed.body()
            body?.candidates?.firstOrNull()?.content?.parts?.joinToString("\n") { it.text ?: "" }
        } catch (e: Exception) {
            Log.e("GeminiClient", "Gemini request failed (${e.javaClass.simpleName}); response details omitted.")
            null
        }
    }
}

