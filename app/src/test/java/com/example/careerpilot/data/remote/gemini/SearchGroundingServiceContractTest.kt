package com.example.careerpilot.data.remote.gemini

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchGroundingServiceContractTest {
    @Test
    fun responseWithoutGroundingMetadataIsNotPresentedAsLiveResearch() {
        val result = SearchGroundingService.buildGroundedResult(
            prompt = "Current compensation research",
            responseText = "An ungrounded model response that must not be shown.",
            searchQueries = emptyList(),
            sources = emptyList()
        )

        assertFalse(result.isLiveSearch)
        assertTrue(result.searchQueriesTriggered.isEmpty())
        assertTrue(result.sources.isEmpty())
        assertTrue(result.summary.contains("without verifiable Google Search grounding"))
        assertFalse(result.summary.contains("ungrounded model response"))
    }

    @Test
    fun liveResearchRequiresSearchQueriesAndHttpsSourceLinks() {
        val noSource = SearchGroundingService.buildGroundedResult(
            prompt = "Current technology research",
            responseText = "Unverified",
            searchQueries = listOf("current technology research"),
            sources = emptyList()
        )
        assertFalse(noSource.isLiveSearch)

        val httpOnly = SearchGroundingService.buildGroundedResult(
            prompt = "Current technology research",
            responseText = "Unverified",
            searchQueries = listOf("current technology research"),
            sources = listOf(GroundedSource("Insecure source", "http://example.test/source"))
        )
        assertFalse(httpOnly.isLiveSearch)

        val grounded = SearchGroundingService.buildGroundedResult(
            prompt = "Current technology research",
            responseText = "A response backed by a verified source.",
            searchQueries = listOf(" current technology research "),
            sources = listOf(
                GroundedSource("Verified source", "https://example.test/source"),
                GroundedSource("Duplicate source", "https://example.test/source")
            )
        )
        assertTrue(grounded.isLiveSearch)
        assertEquals(listOf("current technology research"), grounded.searchQueriesTriggered)
        assertEquals(1, grounded.sources.size)
    }

    @Test
    fun configuredLegacyKeyReturnsHonestUnavailableStateWithoutFabricatedMarketData() = runBlocking {
        GeminiClient.setCustomApiKey("legacy-test-key")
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
