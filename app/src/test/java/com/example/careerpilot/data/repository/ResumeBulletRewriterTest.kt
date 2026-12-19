package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeBulletRewriterTest {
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
