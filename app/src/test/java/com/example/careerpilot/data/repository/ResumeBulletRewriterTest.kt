package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeBulletRewriterTest {
    @Test
    fun wordsDatesAndVersionsDoNotCountAsMeasurements() {
        for (text in listOf("Skilled in helping users", "Handled latency issues", "Optimized queries",
            "Kotlin 2.1.10", "2026", "P99 latency", "15/06/2026", "+91 9876543210", "%", "$", "12\nusers")) {
            assertFalse(text, ResumeEvidence.hasMeasurement(text))
            assertTrue(text, ResumeBulletRewriter.analyzeAndRewriteBullet(text).missingMetrics)
        }
        assertFalse(ResumeEvidence.startsWithAction("Skilled in helping users"))
        assertFalse(ResumeEvidence.startsWithAction("Handled latency issues"))
        assertFalse(ResumeEvidence.startsWithAction("Leadership"))
        assertTrue(ResumeEvidence.startsWithAction("Experience\r\n  • Led a team"))
        assertTrue(ResumeEvidence.startsWithAction("2. Implemented a feature"))
    }

    @Test
    fun measuredBulletsGetConsistentAdviceWithoutClaimingVerification() {
        for (text in listOf("Reduced latency by 250 ms", "Served 1,500 customers", "Saved ₹5,000",
            "Reached 1.25 million users", "12.5%", "2x", "300 QPS", "15 hours", "80 tests")) {
            assertTrue(text, ResumeEvidence.hasMeasurement(text))
            val result = ResumeBulletRewriter.analyzeAndRewriteBullet(text)
            assertFalse(text, result.missingMetrics)
            assertFalse(text, result.weaknessFlags.any { it.startsWith("Describe what changed") })
            assertTrue(text, result.options.single().measuredByY.contains("Check the value"))
        }
    }

    @Test
    fun editPreservesLineEndingsPrefixAndUnrelatedContent() {
        val source = "Worked on login"
        val resume = "Experience\r\n\t•  $source   \r\nWorked on login forms"
        val after = ResumeBulletRewriter.analyzeAndRewriteBullet(source).options.single().rewrittenText
        assertEquals("Experience\r\n\t•  Contributed to login.   \r\nWorked on login forms",
            ResumeBulletEdit.replace(resume, source, after))
    }

    @Test
    fun sampleSubstringDuplicateEmptyAndMultilineDoNotWrite() {
        val old = "Worked on auth"
        for (text in listOf("Unrelated line", "$old screens", "$old\n• $old")) {
            assertTrue(runCatching { ResumeBulletEdit.replace(text, old, "Contributed to auth.") }.isFailure)
        }
        for (candidate in listOf("", old, "Auth\nInjected", "More\rLines")) {
            assertTrue(runCatching { ResumeBulletEdit.replace(old, old, candidate) }.isFailure)
        }
    }

    @Test
    fun editsCannotDropChangeOrDuplicateNumericClaims() {
        for (pair in listOf("12%" to "12", "12" to "12%", "₹5,000" to "5000",
            "8" to "9", "12% 12%" to "12%", "30" to "none")) {
            assertFalse(ResumeBulletEdit.preservesNumbers(pair.first, pair.second))
        }
        assertEquals("-12% latency", ResumeBulletEdit.body("-12% latency"))
        assertTrue(ResumeBulletEdit.preservesNumbers("Up 1.5% for 7 users", "Raised by 1.5% for 7 users"))
    }

    @Test
    fun offlineRewritePreservesSourceFactsAndDoesNotInventMetricsOrTools() {
        val source = "Worked on backend APIs using Kotlin and Spring Boot for user login."
        val result = ResumeBulletRewriter.analyzeAndRewriteBullet(source)
        val option = result.options.single()

        assertTrue(option.rewrittenText.contains("backend APIs"))
        assertTrue(option.rewrittenText.contains("Kotlin"))
        assertTrue(option.rewrittenText.contains("Spring Boot"))
        assertFalse(option.rewrittenText.contains("42%"))
        assertFalse(option.rewrittenText.contains("1,500"))
        assertFalse(option.rewrittenText.contains("99.98%"))
        assertFalse(option.rewrittenText.contains("Kafka"))
        assertEquals(0, option.impactScore)
        assertTrue(option.measuredByY.contains("No verified metric"))
    }

    @Test
    fun existingMetricsArePreservedWithoutAddingNewNumbers() {
        val source = "Reduced failed login attempts by 12% after updating validation rules."
        val result = ResumeBulletRewriter.analyzeAndRewriteBullet(source)
        val rewritten = result.options.single().rewrittenText

        assertTrue(rewritten.contains("12%"))
        assertFalse(rewritten.contains("42%"))
        assertFalse(rewritten.contains("99.9%"))
        assertEquals(0, result.options.single().impactScore)
    }

    @Test
    fun blankBulletReturnsNoGeneratedRewrite() {
        val result = ResumeBulletRewriter.analyzeAndRewriteBullet("   ")
        assertTrue(result.options.isEmpty())
        assertTrue(result.weaknessFlags.single().contains("Enter a real resume bullet"))
    }
}
