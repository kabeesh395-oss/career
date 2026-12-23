package com.example.careerpilot.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.data.model.JobApplication
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.repository.CareerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceSwitchIsolationTest {
    @Test
    fun staleApplicationCannotBeMovedDeletedOrImportedOverOriginalOwner() = runBlocking<Unit> {
        val db = newDatabase()
        try {
            val dao = db.careerDao()
            val current = MutableStateFlow("owner-a")
            val repo = CareerRepository(dao, current, { current.value })
            val a = JobApplication(
                id = "synthetic", userId = "owner-a", company = "Synthetic A",
                roleTitle = "Engineer", stage = "APPLIED", location = "",
                salaryOffered = "", notes = "Owner A only", interviewDate = ""
            )
            dao.insertJobApplication(a)
            current.value = "owner-b"

            assertFalse(repo.updateJobApplicationStage(a, "OFFER"))
            assertFalse(repo.deleteJobApplication(a))
            assertTrue(dao.getRecentAnalyticsFlow("owner-b").first().isEmpty())
            assertFalse(dao.mergeOwnedCloudJobApplication(a.copy(userId = "owner-b", company = "Synthetic B")))
            assertEquals(listOf(a), dao.getJobApplications("owner-a"))
            assertTrue(dao.getJobApplications("owner-b").isEmpty())

            current.value = "owner-a"
            assertTrue(repo.updateJobApplicationStage(a, "SCREENING"))
            assertEquals("SCREENING", dao.getJobApplications("owner-a").single().stage)
            assertTrue(dao.mergeOwnedCloudJobApplication(a.copy(stage = "OFFER")))
            assertEquals("OFFER", dao.getJobApplications("owner-a").single().stage)
            assertTrue(repo.deleteJobApplication(a))
            assertTrue(dao.getJobApplications("owner-a").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun authProfileRefreshPreservesOnlyTheSignedInOwnersFields() = runBlocking<Unit> {
        val db = newDatabase()
        try {
            val dao = db.careerDao()
            val current = MutableStateFlow("owner-a")
            val repo = CareerRepository(dao, current, { current.value })
            val legacyA = UserProfile(id = "owner-a", bio = "Owner A private bio", targetRole = "Designer")
            val priorB = UserProfile(id = "owner-b", bio = "Owner B existing bio", targetRole = "Developer")
            dao.insertOrUpdateProfile(legacyA)
            dao.insertOrUpdateProfile(priorB)
            current.value = "owner-b"

            assertFalse(repo.storeAuthenticatedProfileIdentity("owner-a", "Wrong", "a@example.invalid"))
            assertTrue(repo.storeAuthenticatedProfileIdentity("owner-b", "Synthetic B", "b@example.invalid"))
            assertEquals(legacyA, dao.getUserProfile("owner-a"))
            assertEquals(
                priorB.copy(fullName = "Synthetic B", email = "b@example.invalid"),
                dao.getUserProfile("owner-b")
            )

            current.value = "owner-new"
            assertTrue(repo.storeAuthenticatedProfileIdentity("owner-new", "New", "new@example.invalid"))
            assertEquals(
                UserProfile(id = "owner-new", fullName = "New", email = "new@example.invalid"),
                dao.getUserProfile("owner-new")
            )
        } finally {
            db.close()
        }
    }

    private fun newDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).build()
}
