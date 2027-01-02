package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InterviewPracticeIndicatorTest {
    @Test
    fun indicatorUsesQuestionKeywordCoverageAndBoundedAnswerLengthOnly() {
        val keywords = listOf("idempotency key", "transaction", "cache")
        val (strongerIndicator, strongerMatches) = calculateInterviewPracticeIndicator(
            "I would use an idempotency key, a transaction, and a cache.",
            keywords
        )
        val (weakerIndicator, weakerMatches) = calculateInterviewPracticeIndicator(
            "I would use a transaction.",
            keywords
        )

        assertEquals(3, strongerMatches)
        assertEquals(1, weakerMatches)
        assertTrue(strongerIndicator in 0..100)
        assertTrue(weakerIndicator in 0..100)
        assertTrue(strongerIndicator > weakerIndicator)
    }

    @Test
    fun indicatorCountsWhitespaceSeparatedWordsAndDeduplicatesKeywords() {
        val (indicator, matched) = calculateInterviewPracticeIndicator(
            "  INDEX\nindex\tCACHE  ",
            listOf("index", "INDEX", "cache")
        )

        assertEquals(2, matched)
        assertTrue(indicator in 0..100)
    }

    @Test
    fun onlyFullTermsContributeToThePracticeIndicator() {
        val terms = listOf("lock", "SLO", "query plan", "index", "N+1")
        assertEquals(0, calculateInterviewPracticeIndicator("The clock is slow. N+10", terms).second)
        assertEquals(3, calculateInterviewPracticeIndicator("Indexing, query\n  plan and N+1", terms).second)
    }

    @Test
    fun emptyKeywordCatalogDoesNotDivideByZeroOrInventTechnicalMatches() {
        val (indicator, matched) = calculateInterviewPracticeIndicator("A short answer", emptyList())

        assertEquals(0, matched)
        assertTrue(indicator in 0..100)
    }
}
