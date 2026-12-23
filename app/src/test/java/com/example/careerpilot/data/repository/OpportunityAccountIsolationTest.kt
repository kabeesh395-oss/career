package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.CareerOpportunity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OpportunityAccountIsolationTest {
    @Test
    fun sharedOpportunityCatalogCreatesPrivateFreshProgressForEachAccount() {
        val template = CareerOpportunity(
            id = "hackathon-1",
            title = "Example Hackathon",
            category = "HACKATHON",
            providerOrHost = "Example Host",
            description = "A sample catalog item.",
            officialUrl = "https://example.test",
            status = "REGISTERED",
            userNotes = "Private note",
            reminderSet = true,
            matchScore = 95
        )

        val first = assignOpportunitiesToUser("account-a", listOf(template)).single()
        val second = assignOpportunitiesToUser("account-b", listOf(template)).single()

        assertNotEquals(first.id, second.id)
        assertEquals("account-a", first.userId)
        assertEquals("account-b", second.userId)
        assertEquals("EXPLORING", first.status)
        assertEquals("", first.userNotes)
        assertFalse(first.reminderSet)
        assertEquals(0, first.matchScore)
    }
}
