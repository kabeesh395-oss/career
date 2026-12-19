package com.example.careerpilot.data.remote.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import retrofit2.http.Header
import retrofit2.http.Query

class GeminiClientContractTest {
    @Test
    fun providerKeyIsNotBundledAndCustomKeyIsOnlyHeldInMemory() {
        GeminiClient.setCustomApiKey("")
        assertFalse(GeminiClient.hasValidApiKey())
        GeminiClient.setCustomApiKey("user-supplied-test-key")
        assertTrue(GeminiClient.hasValidApiKey())
        assertEquals("user-supplied-test-key", GeminiClient.getApiKey())
        GeminiClient.setCustomApiKey("")
    }

    @Test
    fun connectivityResponseValidationRejectsMalformedOrUnexpectedPayloads() {
        assertTrue(GeminiClient.isValidConnectivityResponse("""{"status":"ok"}"""))
        assertTrue(GeminiClient.isValidConnectivityResponse(" ```json\n{\"status\":\"ok\"}\n``` "))
        assertFalse(GeminiClient.isValidConnectivityResponse("""{"status":"unexpected"}"""))
        assertFalse(GeminiClient.isValidConnectivityResponse("not-json"))
    }

    @Test
    fun connectivityProbeReportsMissingKeyWithoutSendingARequest() = runBlocking {
        GeminiClient.setCustomApiKey("")
        val result = GeminiClient.verifyConnectivity()
        assertFalse(result.configured)
        assertFalse(result.reachable)
        assertEquals("gemini-2.5-flash", result.model)
        assertEquals(null, result.latencyMs)
        assertTrue(result.message.contains("No Gemini API key"))
    }

    @Test
    fun apiKeyIsSentInHeaderAndNeverInQueryParameters() {
        val method = GeminiApiService::class.java.methods.single { it.name == "generateContent" }
        val firstParameterAnnotations = method.parameterAnnotations.first()
        val keyHeader = firstParameterAnnotations.filterIsInstance<Header>().single()

        assertEquals("x-goog-api-key", keyHeader.value)
        assertFalse(firstParameterAnnotations.any { it is Query })
    }
}
