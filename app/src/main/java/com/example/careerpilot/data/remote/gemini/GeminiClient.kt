package com.example.careerpilot.data.remote.gemini

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class GeminiConnectivityResult(val configured:Boolean,val reachable:Boolean,val model:String,val latencyMs:Long?,val message:String)

/** Retired transport retained as a no-network compatibility facade for offline callers. */
object GeminiClient {
    private val json = Json { ignoreUnknownKeys = true }
    @Suppress("UNUSED_PARAMETER")
    fun setCustomApiKey(key: String) = Unit
    fun getApiKey(): String = ""
    fun hasValidApiKey(): Boolean = false

    internal fun isValidConnectivityResponse(raw: String): Boolean {
        val cleaned = raw.trim()
            .replace(Regex("^```(?:json)?\\s*|\\s*```$"), "")
            .trim()
        return runCatching {
            json.parseToJsonElement(cleaned).jsonObject["status"]?.jsonPrimitive?.content == "ok"
        }.getOrDefault(false)
    }

    suspend fun verifyConnectivity(): GeminiConnectivityResult =
        GeminiConnectivityResult(false, false, "disabled", null, "Gemini is disabled. Offline features remain available.")

    @Suppress("UNUSED_PARAMETER")
    suspend fun generateText(prompt: String, systemPrompt: String? = null): String? = null
}
