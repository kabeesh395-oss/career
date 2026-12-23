package com.example.careerpilot.data.remote.freeai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class OpenRouterFreeClientTest {
    @Test fun freeOnlyAndNoKeyMeansNoRequest() = runBlocking {
        OpenRouterFreeClient.clearSession()
        assertTrue(OpenRouterFreeClient.MODEL.endsWith(":free"))
        assertFalse(OpenRouterFreeClient.configureSession(" "))
        assertNull(OpenRouterFreeClient.generateText("private resume"))
        assertTrue(OpenRouterFreeClient.configureSession("test-session-key"))
        assertTrue(OpenRouterFreeClient.hasValidApiKey())
        OpenRouterFreeClient.clearSession()
        assertFalse(OpenRouterFreeClient.hasValidApiKey())
        assertNull(OpenRouterFreeClient.generateText("private resume"))
    }
}
