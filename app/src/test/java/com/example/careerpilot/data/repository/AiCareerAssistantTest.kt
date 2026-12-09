package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.JobApplication
import com.example.careerpilot.data.model.UserProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCareerAssistantTest {
    private fun application() = JobApplication(
        id = "application-1",
        company = "Example Labs",
        roleTitle = "Junior AI Engineer",
        stage = "WISHLIST",
        location = "",
        salaryOffered = "",
        notes = "",
        interviewDate = ""
    )

    @Test
    fun outreachFallbackDoesNotInventSkillsMetricsAchievementsOrIdentityLinks() {
        val profile = UserProfile(
            fullName = "Test Candidate",
            email = "candidate@example.test",
            headline = "B.Tech AIML Student",
            experienceYears = 0f,
            targetRole = "Junior AI Engineer"
        )

        val letter = AiCareerAssistant.generateOutreachAndCoverLetter(application(), profile, emptyList())
        val allText = listOf(letter.subjectLine, letter.linkedInInMail, letter.tailoredCoverLetter).joinToString(" ")

        assertTrue(letter.subjectLine.contains("Junior AI Engineer"))
        assertTrue(letter.subjectLine.contains("Test Candidate"))
        assertTrue(letter.linkedInInMail.contains("Example Labs"))
        assertTrue(allText.contains("early-career candidate"))
        assertTrue(letter.keySkillsHighlighted.isEmpty())
        assertFalse(allText.contains("99.9%"))
        assertFalse(allText.contains("45%"))
        assertFalse(allText.contains("millions"))
        assertFalse(allText.contains("Senior Engineer"))
        assertFalse(allText.contains("github.com/alexchen"))
        assertFalse(allText.contains("Distributed Systems"))
    }

    @Test
    fun outreachUsesOnlySkillsSuppliedByTheProfile() {
        val profile = UserProfile(fullName = "Candidate", email = "candidate@example.test", experienceYears = 1.5f)
        val letter = AiCareerAssistant.generateOutreachAndCoverLetter(application(), profile, listOf("Kotlin", "Compose", " "))

        assertTrue(letter.keySkillsHighlighted.containsAll(listOf("Kotlin", "Compose")))
        assertFalse(letter.linkedInInMail.contains("Redis"))
        assertFalse(letter.tailoredCoverLetter.contains("Kafka"))
    }

    @Test
    fun interviewRubricProducesBoundedScoreAndExplicitDeterministicFeedback() {
        val result = AiCareerAssistant.evaluateInterviewAnswerWithRubric(
            question = "How would you design a reliable service?",
            userAnswer = "I would monitor latency and throughput, use Redis caching, and define an SLO.",
            category = "System Design"
        )
        assertTrue(result.first in 0..100)
        assertTrue(result.second.contains("Offline practice indicator only"))
        assertTrue(result.second.contains("does not establish technical correctness, clarity, or job readiness"))
        assertTrue(result.third.startsWith("Follow-up:"))
        assertFalse(result.third.contains("celebrity"))
        assertFalse(result.third.contains("10-second"))
    }
}
