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
    fun emptyKeywordCatalogDoesNotDivideByZeroOrInventTechnicalMatches() {
        val (indicator, matched) = calculateInterviewPracticeIndicator("A short answer", emptyList())

        assertEquals(0, matched)
        assertTrue(indicator in 0..100)
    }
}
