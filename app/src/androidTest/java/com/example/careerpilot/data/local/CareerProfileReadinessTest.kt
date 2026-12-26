package com.example.careerpilot.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.model.UserSkill
import com.example.careerpilot.data.repository.CareerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerProfileReadinessTest {
    @Test
    fun customMatchesUseOnlyTheirOwnWorkspaceAndActualSkills() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val user = MutableStateFlow<String?>(null)
            val repo = CareerRepository(db.careerDao(), user, { user.value }, offlineCareerOwner = "local-test")
            val local = repo.analyzeCustomJobDescription("Local", "Developer", "Junior", 0f,
                "Google team: JavaScript, Distributed   Systems and Kotlin")
            assertEquals("local-test", local.userId)
            val posting = repo.jobPostingsFlow.first().single()
            assertEquals(setOf("JavaScript", "Distributed Systems", "Kotlin"), posting.requiredKeywords.toSet())
            assertEquals(local.jobPostingId, posting.id)
            assertEquals(local.id, repo.jobMatchesFlow.first().single().id)
            user.value = "account-b"
            assertTrue(repo.jobPostingsFlow.first().isEmpty())
            assertTrue(repo.jobMatchesFlow.first().isEmpty())
            try {
                repo.recalculateJobMatch(posting.id)
                fail("Cross-account job access must fail")
            } catch (_: IllegalArgumentException) {}
            try {
                repo.analyzeCustomJobDescription("Company", "Artist", "Junior", 0f, "Paint landscapes")
                fail("Unsupported listings should not get invented keywords")
            } catch (_: IllegalArgumentException) {}
            assertTrue(repo.jobPostingsFlow.first().isEmpty())
            repo.analyzeCustomJobDescription("B", "Engineer", "Junior", 1f, "Python and SQL")
            assertEquals("B", repo.jobPostingsFlow.first().single().company)
            user.value = null
            assertEquals(posting.id, repo.jobPostingsFlow.first().single().id)
        } finally { db.close() }
    }

    @Test
    fun deviceLocalProfileSavesAndReadsUnderTheSameOwnerWithoutRewritingLegacy() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.careerDao()
            val user = MutableStateFlow<String?>(null)
            val repository = CareerRepository(dao, user, { user.value }, offlineCareerOwner = "test-device")
            dao.insertOrUpdateProfile(UserProfile(id = "legacy_user", fullName = "Legacy"))
            repository.updateProfile(UserProfile(id = "test-device", fullName = "Local QA", readinessScore = 70))
            assertNull(repository.userProfileFlow.first()?.readinessScore)
            assertEquals("Local QA", repository.userProfileFlow.first()?.fullName)
            assertEquals("Legacy", dao.getUserProfile("legacy_user")?.fullName)
            user.value = "test-owner-b"
            try {
                repository.updateProfile(UserProfile(id = "test-device", fullName = "Stale owner"))
                fail("Must reject an old owner's profile")
            } catch (_: IllegalArgumentException) {}
            assertNull(dao.getUserProfile("test-owner-b"))
            assertEquals("Local QA", dao.getUserProfile("test-device")?.fullName)
        } finally { db.close() }
    }

    @Test
    fun cloudSkillRestoreIsOwnerScopedAndReplaysWithoutDuplicates() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.careerDao()
            val existing = UserSkill(userId = "owner-a", skillName = "Kotlin", category = "Programming", proficiencyLevel = 2)
            dao.insertUserSkill(existing)
            dao.insertUserSkill(existing.copy(userId = "owner-b", proficiencyLevel = 5))
            val rows = listOf(existing.copy(skillName = " kotlin ", proficiencyLevel = 5),
                existing.copy(skillName = "Compose", proficiencyLevel = 3),
                existing.copy(skillName = " compose ", proficiencyLevel = 4),
                existing.copy(userId = "owner-b", skillName = "Not owner A"))
            assertEquals(1, dao.mergeOwnedCloudSkills("owner-a", rows))
            assertEquals(0, dao.mergeOwnedCloudSkills("owner-a", rows))
            assertEquals(2, dao.getUserSkills("owner-a").size)
            assertEquals(2, dao.getUserSkills("owner-a").first { it.skillName == "Kotlin" }.proficiencyLevel)
            assertEquals(1, dao.getUserSkills("owner-b").size)
            dao.upsertOwnedUserSkill("owner-a", existing.copy(proficiencyLevel = 4))
            dao.upsertOwnedUserSkill("owner-a", existing.copy(proficiencyLevel = 4))
            assertEquals(2, dao.getUserSkills("owner-a").size)
            assertEquals(4, dao.getUserSkills("owner-a").first { it.skillName == "Kotlin" }.proficiencyLevel)
            val otherId = dao.getUserSkills("owner-b").single().id
            assertEquals(0, dao.deleteOwnedUserSkill(otherId, "owner-a"))
            assertEquals(1, dao.getUserSkills("owner-b").size)
        } finally { db.close() }
    }
}
