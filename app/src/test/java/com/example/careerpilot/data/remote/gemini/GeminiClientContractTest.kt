package com.example.careerpilot.data.remote.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import retrofit2.http.Header
import retrofit2.http.Query

class GeminiClientContractTest {
    @Test
    fun apiKeyIsSentInHeaderAndNeverInQueryParameters() {
        val method = GeminiApiService::class.java.methods.single { it.name == "generateContent" }
        val firstParameterAnnotations = method.parameterAnnotations.first()
        val keyHeader = firstParameterAnnotations.filterIsInstance<Header>().single()

        assertEquals("x-goog-api-key", keyHeader.value)
        assertFalse(firstParameterAnnotations.any { it is Query })
    }
}
