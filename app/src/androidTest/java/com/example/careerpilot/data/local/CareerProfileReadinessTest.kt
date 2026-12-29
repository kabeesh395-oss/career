package com.example.careerpilot.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.data.model.CareerOpportunity
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.model.UserSkill
import com.example.careerpilot.data.repository.CareerRepository
import com.example.careerpilot.data.repository.ResumeParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerProfileReadinessTest {
    @Test
    fun pasteAndPdfImportPreserveRatingsAndRejectAChangedOwner() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val dao = db.careerDao()
            val owner = "local-test"
            val user = MutableStateFlow<String?>(null)
            val repo = CareerRepository(dao, user, { user.value }, offlineCareerOwner = owner)
            val profile = UserProfile(id = owner, fullName = "M K", email = "mk@example.org",
                targetRole = "Designer", headline = "Student", bio = "My bio", education = "B.Tech", experienceYears = 2f)
            dao.insertOrUpdateProfile(profile)
            dao.insertUserSkill(UserSkill(userId = owner, skillName = "kOtLiN", category = "Programming",
                proficiencyLevel = 2, verified = true, source = "assessment"))
            val original = dao.getUserSkills(owner).single()
            val other = "other-owner"
            dao.insertUserSkill(original.copy(id = 0, userId = other, skillName = "JavaScript", proficiencyLevel = 5))
            val otherSkill = dao.getUserSkills(other).single()
            val text = "SKILLS\nKotlin, JavaScript\nPROJECTS\nGoogle Maps integration"
            val parsed = ResumeParser.parseResumeText(text)
            repo.importResume(parsed, "paste.txt", owner, fromPdf = false)
            val imported = dao.getUserSkills(owner).single { it.skillName == "JavaScript" }
            assertFalse(imported.verified)
            assertEquals(1, imported.proficiencyLevel)
            assertEquals(original, dao.getUserSkills(owner).single { it.id == original.id })
            assertEquals(profile, dao.getUserProfile(owner))

            repo.addOrUpdateUserSkill(imported.copy(proficiencyLevel = 3, source = "self_reported"), owner)
            val edited = dao.getUserSkills(owner).toSet()
            assertEquals(2, edited.size)
            assertEquals(3, edited.single { it.skillName == "JavaScript" }.proficiencyLevel)
            val suggested = parsed.copy(aiParsed = true, email = "guess@example.org",
                skillsDetected = listOf("Go", "Java", "JavaScript", "Kotlin", "Kafka"))
            repo.importResume(suggested, "retry.pdf", owner, fromPdf = true)
            assertEquals(edited, dao.getUserSkills(owner).toSet())
            assertEquals(profile, dao.getUserProfile(owner))
            assertEquals(text, dao.getLatestResumeAudit(owner)?.rawText)
            assertEquals("retry.pdf", dao.getLatestResumeAudit(owner)?.filename)

            user.value = other
            try {
                repo.importResume(parsed, "stale.pdf", owner, fromPdf = true)
                fail("A late result must not write to a different workspace")
            } catch (_: IllegalArgumentException) {}
            assertEquals(listOf(otherSkill), dao.getUserSkills(other))
            assertNull(dao.getUserProfile(other))
            assertNull(dao.getLatestResumeAudit(other))
            assertEquals(2, dao.getResumeAudits(owner).size)
        } finally { db.close() }
    }

    @Test
    fun savedResumeAndReadinessUseTheSameMeasurementEvidence() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val user = MutableStateFlow<String?>(null)
            val dao = db.careerDao()
            val repo = CareerRepository(dao, user, { user.value }, offlineCareerOwner = "local-test")
            suspend fun missingMeasurement() = dao.getAuditIssues("local-test").any { it.ruleId == "RULE_RES_METRICS_XYZ" }

            val plain = repo.analyzeResumeText("Skilled in helping users", "resume.txt")
            assertEquals(58, plain.impactScore)
            assertTrue(plain.strengths.isBlank())
            assertTrue(plain.weaknesses.contains("No measurement detected"))
            assertTrue(missingMeasurement())

            val action = repo.analyzeResumeText("Reduced latency", "resume.txt")
            assertEquals(74, action.impactScore)
            assertTrue(missingMeasurement())

            val measured = repo.analyzeResumeText("Reduced latency by 250 ms", "resume.txt")
            assertEquals(88, measured.impactScore)
            assertFalse(measured.weaknesses.contains("No measurement detected"))
            assertFalse(missingMeasurement())
            assertEquals(measured.rawText, dao.getLatestResumeAudit("local-test")?.rawText)
        } finally { db.close() }
    }

    @Test
    fun rewriteRequiresTheOriginalWorkspaceAndUnchangedResume() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val user = MutableStateFlow<String?>(null)
            val dao = db.careerDao()
            val repo = CareerRepository(dao, user, { user.value }, offlineCareerOwner = "local-test")
            val source = "Worked on Kotlin documentation"
            val suggestion = "Contributed to Kotlin documentation."
            suspend fun rejected(id: Long, line: String = source) {
                try {
                    repo.applyBulletReplacement(line, suggestion, "local-test", id)
                    fail("An unavailable, ambiguous or stale line cannot create a revision")
                } catch (_: IllegalArgumentException) {}
            }
            rejected(1L)
            assertTrue(dao.getResumeAudits("local-test").isEmpty())
            repo.analyzeResumeText("Experience\r\n• $source\r\nSkills", "resume.txt")
            val first = requireNotNull(dao.getLatestResumeAudit("local-test"))
            rejected(first.id, "Worked on Kotlin")
            rejected(first.id, "Sample")
            user.value = "other-account"
            rejected(first.id)
            assertTrue(dao.getResumeAudits("other-account").isEmpty())
            user.value = null
            assertEquals(listOf(first), dao.getResumeAudits("local-test"))
            repo.applyBulletReplacement(source, suggestion, "local-test", first.id)
            val revised = requireNotNull(dao.getLatestResumeAudit("local-test"))
            assertEquals("Experience\r\n• $suggestion\r\nSkills", revised.rawText)
            assertEquals(first.filename, revised.filename)
            assertNotEquals(first.id, revised.id)
            rejected(first.id)
            try {
                dao.insertResumeRevision(first.id, first.copy(id = 0))
                fail("A competing write must invalidate the original preview")
            } catch (_: IllegalArgumentException) {}
            assertEquals(listOf(revised, first), dao.getResumeAudits("local-test"))
            repo.analyzeResumeText("$source\n- $source", "duplicate.txt")
            val duplicate = requireNotNull(dao.getLatestResumeAudit("local-test"))
            rejected(duplicate.id)
            assertEquals(3, dao.getResumeAudits("local-test").size)
        } finally { db.close() }
    }

    @Test
    fun jobMatchIgnoresResumeEmailButKeepsTheOriginalContact() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val dao = db.careerDao()
            val user = MutableStateFlow<String?>(null)
            val owner = "local-test"
            val repo = CareerRepository(dao, user, { user.value }, offlineCareerOwner = owner)
            val text = "SKILLS\nKotlin\nContact: java@go.example"
            val audit = repo.importResume(ResumeParser.parseResumeText(text), "resume.txt", owner, fromPdf = false)
            assertEquals("Kotlin", audit.skillsDetected)
            assertEquals(text, dao.getLatestResumeAudit(owner)?.rawText)
            assertEquals("java@go.example", dao.getUserProfile(owner)?.email)

            val match = repo.analyzeCustomJobDescription("Company", "Developer", "Junior", 0f,
                "Kotlin, Java and Go. Send applications to git@aws.example")
            assertEquals(listOf("Kotlin"), match.matchedKeywords)
            assertEquals(setOf("Java", "Go"), match.missingRequiredKeywords.toSet())
            assertEquals(match.matchedKeywords, repo.recalculateJobMatch(match.jobPostingId).matchedKeywords)
        } finally { db.close() }
    }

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
    fun customOpportunityUsesThePersistedOwnerAndIdAcrossEdits() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val dao = db.careerDao()
            val user = MutableStateFlow<String?>(null)
            val owner = "device-test"
            val repository = CareerRepository(dao, user, { user.value }, offlineCareerOwner = owner)
            val draft = CareerOpportunity(
                id = "custom_qa", title = "QA career workshop", category = "HACKATHON",
                providerOrHost = "QA organizer", description = "", officialUrl = "https://example.org",
                status = "BOOKMARKED"
            )
            dao.insertOpportunity(draft.copy(id = "old-unassigned", userId = "legacy_user"))
            dao.insertOpportunity(draft.copy(id = "other-account", userId = "owner-b"))
            val saved = checkNotNull(repository.addCustomOpportunity(draft, owner))
            assertEquals(owner, saved.userId)
            assertNotEquals(draft.id, saved.id)
            assertEquals(0, saved.matchScore)
            assertEquals(listOf(saved), repository.opportunitiesFlow.first())
            assertNull(repository.updateOpportunityNotes(draft.id, "wrong ID", owner))
            assertEquals("Prepare slides", repository.updateOpportunityNotes(saved.id, "Prepare slides", owner)?.userNotes)
            assertEquals("PREPARING", repository.updateOpportunityStatus(saved.id, "PREPARING", owner)?.status)
            assertEquals(true, repository.toggleOpportunityReminder(saved.id, true, owner)?.reminderSet)
            val reloaded = checkNotNull(dao.getOpportunityById(saved.id, owner))
            assertEquals("Prepare slides", reloaded.userNotes)
            assertEquals("PREPARING", reloaded.status)
            assertTrue(reloaded.reminderSet)
            user.value = "owner-b"
            assertNull(repository.updateOpportunityNotes(saved.id, "stale", owner))
            assertNull(repository.updateOpportunityStatus(saved.id, "COMPLETED", "owner-b"))
            assertNull(repository.addCustomOpportunity(draft, owner))
            assertEquals(reloaded, dao.getOpportunityById(saved.id, owner))
            assertEquals(listOf("other-account"), repository.opportunitiesFlow.first().map { it.id })
            val other = checkNotNull(repository.addCustomOpportunity(draft, "owner-b"))
            assertNotEquals(saved.id, other.id)
            assertEquals("owner-b", other.userId)
            user.value = null
            assertEquals(listOf(reloaded), repository.opportunitiesFlow.first())
            assertEquals("", dao.getOpportunityById("old-unassigned", "legacy_user")?.userNotes)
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
            assertEquals(1, dao.mergeMissingOwnedSkills("owner-a", rows))
            assertEquals(0, dao.mergeMissingOwnedSkills("owner-a", rows))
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
