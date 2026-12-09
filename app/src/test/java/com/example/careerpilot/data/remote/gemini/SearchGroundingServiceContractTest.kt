package com.example.careerpilot.data.remote.gemini

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchGroundingServiceContractTest {
    @Test
    fun missingGeminiKeyReturnsHonestUnavailableStateWithoutFabricatedMarketData() = runBlocking {
        GeminiClient.setCustomApiKey("")
        try {
            val result = SearchGroundingService.queryMarketIntelligence("Find current compensation and interview data")

            assertFalse(result.isLiveSearch)
            assertTrue(result.sources.isEmpty())
            assertTrue(result.searchQueriesTriggered.isEmpty())
            assertTrue(result.summary.contains("No current"))
            assertTrue(result.summary.contains("not substitute invented benchmarks"))
            assertFalse(result.summary.contains("240,000"))
            assertFalse(result.summary.contains("10M+ QPS"))
            assertFalse(result.summary.contains("Levels.fyi"))
        } finally {
            GeminiClient.setCustomApiKey("")
        }
    }
}
