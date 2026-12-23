package com.example.careerpilot.data.remote.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class GeminiClientContractTest {
    @Test
    fun legacyKeyCannotEnableCloudTransport() {
        GeminiClient.setCustomApiKey("user-supplied-test-key")
        assertFalse(GeminiClient.hasValidApiKey())
        assertEquals("", GeminiClient.getApiKey())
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
        GeminiClient.setCustomApiKey("user-supplied-test-key")
        val result = GeminiClient.verifyConnectivity()
        assertFalse(result.configured)
        assertFalse(result.reachable)
        assertEquals("disabled", result.model)
        assertEquals(null, result.latencyMs)
        assertTrue(result.message.contains("disabled"))
    }

    @Test
    fun generationReturnsUnavailableEvenWithLegacyKey() = runBlocking {
        GeminiClient.setCustomApiKey("legacy-test-key")
        assertEquals(null, GeminiClient.generateText("private resume data"))
    }
}
