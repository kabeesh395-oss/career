package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.LearningResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LearningResourceAccountIsolationTest {
    @Test
    fun sharedLearningTemplatesAreCopiedAsFreshProgressForEachAccount() {
        val template = LearningResource(
            id = 99,
            userId = "legacy_user",
            title = "Kotlin Coroutines",
            provider = "Official Docs",
            url = "https://kotlinlang.org/docs/coroutines-overview.html",
            category = "Programming",
            estimatedMinutes = 30,
            difficulty = "Beginner",
            status = "COMPLETED",
            progressPercent = 100,
            startedAt = 10L,
            completedAt = 20L,
            lastStudiedAt = 20L,
            studyMinutesSpent = 45,
            notes = "Private account notes",
            isCompleted = true
        )

        val first = assignLearningResourcesToUser("account-a", listOf(template)).single()
        val second = assignLearningResourcesToUser("account-b", listOf(template)).single()

        assertEquals("account-a", first.userId)
        assertEquals("account-b", second.userId)
        assertEquals(0L, first.id)
        assertEquals(0L, second.id)
        assertEquals("NOT_STARTED", first.status)
        assertEquals(0, first.progressPercent)
        assertEquals(0, first.studyMinutesSpent)
        assertEquals("", first.notes)
        assertFalse(first.isCompleted)
        assertEquals("Kotlin Coroutines", first.title)
    }
}
