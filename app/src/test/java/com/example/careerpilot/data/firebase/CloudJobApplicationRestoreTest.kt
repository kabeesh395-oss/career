package com.example.careerpilot.data.firebase

import org.junit.Assert.*
import org.junit.Test

class CloudJobApplicationRestoreTest {
    private val record = mapOf<String, Any?>(
        "id" to "application-a",
        "company" to "Example Company",
        "roleTitle" to "Android Developer",
        "stage" to "WISHLIST",
        "appliedDate" to 1770000000000L
    )

    @Test
    fun missingOptionalFieldsNeverInventSalaryLocationScoreOrInterview() {
        val app = cloudJobApplication("application-a", "owner-a", record)!!
        assertEquals("owner-a", app.userId)
        assertEquals("application-a", app.id)
        assertEquals("", app.location)
        assertEquals("", app.salaryOffered)
        assertEquals("", app.interviewDate)
        assertEquals("", app.notes)
        assertEquals(0, app.matchScore)
        assertEquals(1770000000000L, app.appliedDate)
        assertEquals("WISHLIST", app.stage)
    }

    @Test
    fun recordsWithInvalidIdentityRequiredFieldsOrEvidenceAreRejected() {
        assertNull(cloudJobApplication("different", "owner-a", record))
        assertNull(cloudJobApplication("application-a", "", record))
        assertNull(cloudJobApplication("application-a", "owner-a", record - "company"))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("roleTitle" to " ")))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("stage" to "UNKNOWN")))
        assertNull(cloudJobApplication("application-a", "owner-a", record - "appliedDate"))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("appliedDate" to 1.5)))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("matchScore" to 101)))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("matchScore" to 22.5)))
        assertNull(cloudJobApplication("application-a", "owner-a", record + ("salaryOffered" to 45000)))
    }

    @Test
    fun recordedFieldsAndLegacyMissingIdAreRestoredUnderTheCapturedOwner() {
        val app = cloudJobApplication("application-a", "owner-b", (record - "id") + mapOf(
            "userId" to "untrusted-owner",
            "matchScore" to 73L,
            "salaryOffered" to "₹6 LPA",
            "location" to "Coimbatore",
            "notes" to "Applied through the company site"
        ))!!
        assertEquals("application-a", app.id)
        assertEquals("owner-b", app.userId)
        assertEquals(73, app.matchScore)
        assertEquals("₹6 LPA", app.salaryOffered)
        assertEquals("Coimbatore", app.location)
        assertEquals("Applied through the company site", app.notes)
    }
}
