package com.example.careerpilot

import com.example.careerpilot.data.model.*
import com.example.careerpilot.data.repository.BenchmarkCatalog
import com.example.careerpilot.data.repository.applyCareerStarterRole
import com.example.careerpilot.data.repository.buildAtsResumeText
import com.example.careerpilot.data.repository.createSelfReportedSkill
import com.example.careerpilot.data.repository.shouldSeedInitialCodingChallenges
import org.junit.Assert.*
import org.junit.Test

class CareerLogicTest {

    @Test
    fun testRoleBenchmarksDefined() {
        val roles = BenchmarkCatalog.ROLE_BENCHMARKS
        assertTrue("Role benchmarks should not be empty", roles.isNotEmpty())
        assertTrue("Full Stack Engineer benchmark exists", roles.containsKey("Full Stack Engineer"))
        assertTrue("DevOps / Cloud Architect benchmark exists", roles.containsKey("DevOps / Cloud Architect"))

        val fullStackSkills = roles["Full Stack Engineer"]
        assertNotNull(fullStackSkills)
        assertTrue(fullStackSkills!!.any { it.skill == "TypeScript" })
    }

    @Test
    fun testInterviewQuestionsAvailability() {
        val questions = BenchmarkCatalog.INTERVIEW_QUESTIONS
        assertEquals("Should have 4 core technical interview questions", 4, questions.size)
        assertTrue(questions.any { it.category == "Distributed Systems & System Design" })
        assertTrue(questions.any { it.category == "Database Performance & Optimization" })
    }

    @Test
    fun testInitialLearningResources() {
        val resources = BenchmarkCatalog.INITIAL_LEARNING_RESOURCES
        assertTrue("Curated learning resources should exist", resources.isNotEmpty())
        assertTrue(resources.any { it.second.contains("Martin Kleppmann") })
    }

    @Test
    fun testHighSelfReportedSkillIsNotMarkedVerified() {
        val skill = createSelfReportedSkill("Python", "Programming", 5)
        assertEquals(5, skill.proficiencyLevel)
        assertFalse(skill.verified)
        assertEquals("self_reported", skill.source)
    }

    @Test
    fun testAtsResumeExportUsesOnlyUserEvidence() {
        val profile = UserProfile(
            fullName = "Kabeesh Example",
            email = "candidate@example.test",
            location = "Coimbatore",
            targetRole = "AI / Machine Learning Engineer",
            bio = "B.Tech student building tested AI applications.",
            education = "B.Tech Artificial Intelligence and Machine Learning",
            experienceYears = 0.0f
        )
        val skills = listOf(
            UserSkill(skillName = "Python", category = "Programming", proficiencyLevel = 4, verified = false, source = "self_reported")
        )
        val projects = listOf(
            PortfolioProject(
                title = "StudyMate",
                description = "A study assistant with regression-tested document workflows.",
                repositoryUrl = "https://github.com/example/studymate",
                liveUrl = "",
                status = "completed",
                technologies = "Kotlin, TypeScript",
                skillsTargeted = "Android, Full Stack"
            ),
            PortfolioProject(
                title = "Legacy Starter Example",
                description = "A preset example inserted by an old career template.",
                repositoryUrl = "https://github.com/alexchen/compose-fintech",
                liveUrl = "",
                status = "completed",
                technologies = "Kotlin",
                skillsTargeted = "Android"
            )
        )

        val export = buildAtsResumeText(profile, skills, projects)

        assertTrue(export.contains("KABEESH EXAMPLE"))
        assertTrue(export.contains("B.Tech Artificial Intelligence and Machine Learning"))
        assertTrue(export.contains("Python (Level 4, self-reported)"))
        assertTrue(export.contains("StudyMate"))
        assertTrue(export.contains("No professional experience has been added."))
        assertFalse(export.contains("CloudScale Systems"))
        assertFalse(export.contains("University of California"))
        assertFalse(export.contains("99.99%"))
        assertFalse(export.contains("alexchen"))
        assertFalse(export.contains("3.8/4.0"))
    }

    @Test
    fun testCareerStarterPresetPreservesUserProfileData() {
        val original = UserProfile(
            id = "old-user-id",
            fullName = "Existing User",
            email = "user@example.test",
            headline = "B.Tech AIML Student",
            bio = "Existing profile biography",
            location = "Coimbatore",
            education = "B.Tech AIML",
            experienceYears = 0.0f,
            targetRole = "Student",
            targetIndustry = "AI",
            targetSalary = "Not specified",
            targetCompanyTier = "Any",
            readinessScore = 37,
            onboardingCompleted = true
        )

        val updated = applyCareerStarterRole(original, "user-123", "  AI / Machine Learning Engineer  ")

        assertEquals("user-123", updated.id)
        assertEquals("AI / Machine Learning Engineer", updated.targetRole)
        assertEquals(original.fullName, updated.fullName)
        assertEquals(original.email, updated.email)
        assertEquals(original.headline, updated.headline)
        assertEquals(original.bio, updated.bio)
        assertEquals(original.location, updated.location)
        assertEquals(original.education, updated.education)
        assertEquals(original.experienceYears, updated.experienceYears)
        assertEquals(original.targetIndustry, updated.targetIndustry)
        assertEquals(original.targetSalary, updated.targetSalary)
        assertEquals(original.targetCompanyTier, updated.targetCompanyTier)
        assertEquals(original.readinessScore, updated.readinessScore)
        assertEquals(original.onboardingCompleted, updated.onboardingCompleted)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testCareerStarterPresetRejectsBlankRole() {
        applyCareerStarterRole(UserProfile(id = "user-123"), "user-123", "   ")
    }

    @Test
    fun testCodingChallengeCatalogInitializationGuard() {
        val initialChallenges = BenchmarkCatalog.INITIAL_CODING_CHALLENGES
        assertTrue("Coding challenge seeds should not be empty", initialChallenges.isNotEmpty())

        val seedChallengeId = initialChallenges.first().id
        assertTrue("Seed challenge IDs should be unique", initialChallenges.map { it.id }.toSet().size == initialChallenges.size)
        assertTrue("An empty catalog should be seeded", shouldSeedInitialCodingChallenges(seedChallengeId, null))
        assertFalse(
            "An existing seed challenge must prevent re-seeding and preserve user progress",
            shouldSeedInitialCodingChallenges(seedChallengeId, initialChallenges.first())
        )
        assertFalse("A missing seed ID must not trigger a partial seed", shouldSeedInitialCodingChallenges(null, null))
    }

    @Test
    fun testAuditEngineEvaluation() {
        val profile = UserProfile(
            fullName = "Alex Rivera",
            targetRole = "Full Stack Engineer",
            experienceYears = 3.5f,
            readinessScore = 76
        )

        val skills = listOf(
            UserSkill(
                id = 1L,
                skillName = "Kotlin / TypeScript",
                category = "Languages",
                proficiencyLevel = 4,
                verified = true,
                source = "github_verified"
            ),
            UserSkill(
                id = 2L,
                skillName = "Distributed Systems",
                category = "Backend",
                proficiencyLevel = 4,
                verified = false,
                source = "self_reported"
            )
        )

        val projects = listOf(
            PortfolioProject(
                id = 1L,
                title = "Cloud API Gateway",
                description = "High throughput reverse proxy with Docker containers",
                repositoryUrl = "https://github.com/alex/gateway",
                liveUrl = "https://gateway.example.com",
                status = "completed",
                technologies = "Kotlin, Ktor, Docker",
                skillsTargeted = "Backend, Distributed Systems"
            )
        )

        val (issues, summary) = com.example.careerpilot.data.repository.AuditEngine.evaluateCandidate(
            profile = profile,
            skills = skills,
            projects = projects,
            latestResume = null,
            interviewAnswers = emptyList(),
            integrations = listOf(
                IntegrationAccount(
                    provider = "github",
                    username = "alex_dev",
                    isConnected = true,
                    connectionStatus = "CONNECTED",
                    lastSyncedAt = System.currentTimeMillis(),
                    details = "Verified"
                )
            )
        )

        assertNotNull(issues)
        assertTrue("Should detect missing ATS resume", issues.any { it.ruleId == "RULE_RES_AUDIT_MISSING" })
        assertTrue("Should detect missing interview telemetry", issues.any { it.ruleId == "RULE_INTERVIEW_TELEMETRY_DEFICIT" })
        assertNotNull("Net audit score should be calculated", summary.netAuditScore)
        assertTrue("Net audit score should be <= readinessScore", summary.netAuditScore!! <= (summary.readinessScore ?: 100))
        assertTrue("Evidence coverage percent should be > 0", summary.evidenceCoveragePercent > 0)
    }

    @Test
    fun testLearningResourceWorkflowInitialState() {
        val resource = LearningResource(
            id = 1L,
            title = "Designing Data-Intensive Applications",
            url = "https://dataintensive.net",
            provider = "O'Reilly",
            category = "Architecture",
            resourceType = "Course",
            difficulty = "Advanced",
            estimatedMinutes = 180,
            status = "NOT_STARTED",
            progressPercent = 0,
            quizQuestion = "Which consensus algorithm uses leader election?",
            quizOptions = "Raft / Paxos|Two-Phase Locking|Consistent Hashing",
            quizCorrectIndex = 0
        )

        assertEquals("NOT_STARTED", resource.status)
        assertEquals(0, resource.progressPercent)
        assertFalse(resource.isCompleted)
        assertEquals(0, resource.quizCorrectIndex)
    }

    @Test
    fun testInitialOpportunitiesCatalog() {
        val opportunities = BenchmarkCatalog.INITIAL_OPPORTUNITIES
        assertTrue("Opportunities catalog should not be empty", opportunities.isNotEmpty())
        assertTrue("Should have certifications", opportunities.any { it.category == "CERTIFICATION" })
        assertTrue("Should have hackathons", opportunities.any { it.category == "HACKATHON" })
        assertTrue("Should have fellowships", opportunities.any { it.category == "FELLOWSHIP" })
        assertTrue("Should have open source programs", opportunities.any { it.category == "OPEN_SOURCE" })

        // Check required fields & URLs
        opportunities.forEach { opp ->
            assertTrue("Opportunity must have title", opp.title.isNotBlank())
            assertTrue("Opportunity must have provider", opp.providerOrHost.isNotBlank())
            assertTrue("Opportunity must have official URL", opp.officialUrl.startsWith("http"))
            assertTrue("Opportunity must have match score between 0 and 100", opp.matchScore in 0..100)
        }
    }
}
