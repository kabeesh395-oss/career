package com.example.careerpilot.data.remote.gemini

data class SearchGroundedResult(
    val query: String,
    val summary: String,
    val searchQueriesTriggered: List<String>,
    val sources: List<GroundedSource>,
    val isLiveSearch: Boolean,
    val timestamp: String = java.text.SimpleDateFormat("MMM dd, yyyy HH:mm", java.util.Locale.US).format(java.util.Date())
)

data class GroundedSource(
    val title: String,
    val url: String
)

object SearchGroundingService {

    /** Live market data is unavailable until a verified free data source is integrated. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun queryMarketIntelligence(
        prompt: String,
        systemPrompt: String = ""
    ): SearchGroundedResult = getOfflineSearchGroundingFallback(prompt)

    /**
     * Specialized Search Grounded queries
     */
    suspend fun fetchCompanyInterviewIntel(company: String, role: String): SearchGroundedResult {
        val prompt = "Find current 2025/2026 technical interview process, coding/system design questions, behavioral questions, and hiring bar for $role at $company. Include specific recent interview loops, rounds, and what interviewers look for."
        return queryMarketIntelligence(prompt)
    }

    suspend fun fetchCompensationBenchmarks(role: String, location: String, level: String): SearchGroundedResult {
        val prompt = "Find 2025/2026 total compensation benchmarks (Base Salary, Equity/RSU grant over 4 years, Sign-on Bonus, and Annual Bonus) for $level $role in $location across Tier-1 tech firms (Google, Meta, Apple, Amazon, Microsoft, Stripe, OpenAI, Anthropic). Give exact percentile bands (25th, 50th, 75th, 90th percentile)."
        return queryMarketIntelligence(prompt)
    }

    suspend fun fetchTrendingTechSkills(): SearchGroundedResult {
        val prompt = "What are the highest demand programming languages, frameworks, AI engineering tools, distributed systems technologies, and cloud architectures in tech hiring for 2025/2026? Include which skills yield highest salary premiums."
        return queryMarketIntelligence(prompt)
    }

    internal fun buildGroundedResult(
        prompt: String,
        responseText: String,
        searchQueries: List<String>,
        sources: List<GroundedSource>
    ): SearchGroundedResult {
        val verifiedQueries = searchQueries.map(String::trim).filter(String::isNotEmpty).distinct()
        val verifiedSources = sources.filter { it.url.startsWith("https://", ignoreCase = true) }
            .distinctBy { it.url }
        if (verifiedQueries.isEmpty() || verifiedSources.isEmpty()) {
            return SearchGroundedResult(
                query = prompt,
                summary = "Gemini returned a response without verifiable Google Search grounding metadata and HTTPS source links. No current market research is shown. Retry the search to obtain cited evidence.",
                searchQueriesTriggered = emptyList(),
                sources = emptyList(),
                isLiveSearch = false
            )
        }
        return SearchGroundedResult(
            query = prompt,
            summary = responseText,
            searchQueriesTriggered = verifiedQueries,
            sources = verifiedSources,
            isLiveSearch = true
        )
    }

    private fun getOfflineSearchGroundingFallback(prompt: String): SearchGroundedResult {
        return SearchGroundedResult(
            query = prompt,
            summary = "Live market research is unavailable because the cloud provider has been disabled. No current compensation, hiring, interview or technology-market data was retrieved. Career Hub will not substitute invented benchmarks or generic links for live research.",
            searchQueriesTriggered = emptyList(),
            sources = emptyList(),
            isLiveSearch = false
        )
    }
}
