package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.JobApplication
import org.junit.Assert.assertEquals
import org.junit.Test

class JobApplicationMatchScoreTest {
    @Test
    fun manuallyAddedApplicationHasNoInventedMatchScore() {
        val application = JobApplication(
            id = "app-test",
            userId = "account-a",
            company = "Example Company",
            roleTitle = "Junior Android Developer",
            stage = "WISHLIST",
            location = "",
            salaryOffered = "",
            notes = "",
            interviewDate = ""
        )
        assertEquals(0, application.matchScore)
    }
}
