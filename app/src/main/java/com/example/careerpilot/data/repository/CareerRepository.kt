package com.example.careerpilot.data.repository

import com.example.careerpilot.data.local.CareerDao
import com.example.careerpilot.data.model.*
import com.example.careerpilot.data.remote.github.GitHubApiClient
import com.example.careerpilot.data.remote.github.GitHubRepoItem
import com.example.careerpilot.data.remote.github.GitHubValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun nextSprintCompletedMilestones(currentCompleted: Int, totalMilestones: Int, selectedIndex: Int): Int? {
    if (selectedIndex !in 0 until totalMilestones) return null
    return when {
        selectedIndex < currentCompleted -> selectedIndex
        selectedIndex == currentCompleted -> currentCompleted + 1
        else -> null
    }
}
internal fun skillSprintIdForUser(userId: String, templateId: String): String =
    "sprint_${UUID.nameUUIDFromBytes((userId + ":" + templateId).toByteArray(Charsets.UTF_8))}"

internal fun codingChallengeIdForUser(userId: String, templateId: String): String =
    "challenge_${UUID.nameUUIDFromBytes((userId + ":" + templateId).toByteArray(Charsets.UTF_8))}"

internal fun opportunityIdForUser(userId: String, templateId: String): String =
    "opportunity_${UUID.nameUUIDFromBytes((userId + ":" + templateId).toByteArray(Charsets.UTF_8))}"

internal fun assignOpportunitiesToUser(userId: String, templates: List<CareerOpportunity>): List<CareerOpportunity> =
    templates.map { template ->
        template.copy(
            id = opportunityIdForUser(userId, template.id),
            userId = userId,
            status = "EXPLORING",
            userNotes = "",
            reminderSet = false,
            matchScore = 0
        )
    }

internal fun assignLearningResourcesToUser(userId: String, templates: List<LearningResource>): List<LearningResource> =
    templates.map { template ->
        template.copy(
            id = 0,
            userId = userId,
            status = "NOT_STARTED",
            progressPercent = 0,
            startedAt = null,
            completedAt = null,
            lastStudiedAt = null,
            studyMinutesSpent = 0,
            notes = "",
            isCompleted = false
        )
    }

internal fun isSkillGapForActiveRole(gap: SkillGap, activeRole: String): Boolean =
    activeRole.isNotBlank() && gap.targetRole.trim().equals(activeRole.trim(), ignoreCase = true)

internal fun buildSkillSprintFromGap(userId: String, gap: SkillGap): SkillSprint {
    val skill = gap.skillName.trim().ifBlank { "Selected skill" }
    val role = gap.targetRole.trim().ifBlank { "your target role" }
    val current = gap.currentLevel.coerceIn(0, 5)
    val required = gap.requiredLevel.coerceIn(1, 5)
    return SkillSprint(
        id = skillSprintIdForUser(userId, "gap:${gap.id}"),
        userId = userId,
        sourceGapId = gap.id,
        sprintTitle = "$skill Practice Sprint",
        targetSkill = skill,
        description = "Generated from your saved $role skill gap (current self-reported level $current/5; target $required/5; priority ${gap.priority}). Practice guidance only; no credential or skill level is verified.",
        durationDays = 7,
        currentDay = 1,
        milestoneTasks = listOf(
            "Review official $skill documentation and summarize three core concepts.",
            "Complete a small beginner exercise with $skill and save your work.",
            "Build one role-relevant feature for $role that uses $skill; document assumptions and edge cases.",
            "Add tests, review the result, and write a short README describing what you learned."
        ),
        completedMilestones = 0,
        badgeName = "Self-reported practice",
        rewardXp = 0,
        isClaimed = false
    )
}

internal fun calculateInterviewPracticeIndicator(answerText: String, keywords: List<String>): Pair<Int, Int> {
    val terms = InterviewTerms(answerText)
    val distinctKeywords = keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    val matchedKeywords = distinctKeywords.count(terms::mentions)
    val wordCount = answerText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    val keywordSignal = if (distinctKeywords.isEmpty()) 0f else matchedKeywords.toFloat() / distinctKeywords.size
    val lengthSignal = min(wordCount, 120).toFloat() / 120f
    val indicator = (keywordSignal * 70f + lengthSignal * 30f).roundToInt().coerceIn(0, 100)
    return indicator to matchedKeywords
}

internal fun isSprintReadyToClaim(sprint: SkillSprint): Boolean =
    sprint.milestoneTasks.isNotEmpty() &&
        sprint.completedMilestones == sprint.milestoneTasks.size &&
        !sprint.isClaimed

class CareerRepository(
    private val dao: CareerDao,
    private val userIdFlow: Flow<String?> = flowOf(null),
    private val userIdProvider: () -> String? = { null },
    private val offlineCareerOwner: String? = null
) {

    fun currentUid(): String = userIdProvider() ?: "legacy_user"

    // New on-device practice/CRM records never reveal legacy or signed-in account history.
    fun currentCareerStorageOwner(): String =
        userIdProvider() ?: offlineCareerOwner ?: currentUid()

    fun canStartConversationalInterview(): Boolean =
        userIdProvider() != null || offlineCareerOwner != null

    // A device-only profile uses the same deliberately isolated owner as local audits and interviews.
    fun currentProfileOwner(): String? =
        resolveAuditOwner(userIdProvider())?.takeUnless { it.isBlank() || it == "legacy_user" }

    @OptIn(ExperimentalCoroutinesApi::class)
    val userProfileFlow: Flow<UserProfile?> = userIdFlow.flatMapLatest { uid ->
        val owner = resolveAuditOwner(uid)?.takeUnless { it.isBlank() || it == "legacy_user" }
        if (owner == null) flowOf(null) else dao.getUserProfileFlow(owner)
    }

    suspend fun profileSnapshotForOwner(expectedOwner: String): UserProfile = withContext(Dispatchers.IO) {
        require(expectedOwner == currentProfileOwner()) { "The profile workspace changed." }
        dao.getUserProfile(expectedOwner) ?: UserProfile(id = expectedOwner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val userSkillsFlow: Flow<List<UserSkill>> = userIdFlow.flatMapLatest { uid ->
        val owner = resolveAuditOwner(uid)
        if (owner == null) flowOf(emptyList()) else dao.getUserSkillsFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val skillGapsFlow: Flow<List<SkillGap>> = userIdFlow.flatMapLatest { uid ->
        val owner = resolveAuditOwner(uid)
        if (owner == null) flowOf(emptyList()) else dao.getSkillGapsFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeRoadmapFlow: Flow<Roadmap?> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(null) else dao.getActiveRoadmapFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val roadmapItemsFlow: Flow<List<RoadmapItem>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getRoadmapItemsFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val projectsFlow: Flow<List<PortfolioProject>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getProjectsFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val latestResumeAuditFlow: Flow<ResumeAudit?> = userIdFlow.flatMapLatest { uid ->
        val owner = resolveAuditOwner(uid)
        if (owner == null) flowOf(null) else dao.getLatestResumeAuditFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val resumeAuditsFlow: Flow<List<ResumeAudit>> = userIdFlow.flatMapLatest { uid ->
        val owner = resolveAuditOwner(uid)
        if (owner == null) flowOf(emptyList()) else dao.getResumeAuditsFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val interviewsFlow: Flow<List<InterviewSession>> = userIdFlow.flatMapLatest { uid ->
        val owner = uid?.takeIf { it.isNotBlank() } ?: offlineCareerOwner
        if (owner == null) flowOf(emptyList()) else dao.getInterviewsFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val learningResourcesFlow: Flow<List<LearningResource>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getLearningResourcesFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val integrationsFlow: Flow<List<IntegrationAccount>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getIntegrationsFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val recentAnalyticsFlow: Flow<List<AnalyticsEvent>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getRecentAnalyticsFlow(uid)
    }

    private fun resolveAuditOwner(uid: String?): String? =
        uid?.takeIf { it.isNotBlank() } ?: offlineCareerOwner

    fun currentAuditOwner(): String? = resolveAuditOwner(userIdProvider())

    val auditOwnerFlow: Flow<String?> = userIdFlow.map(::resolveAuditOwner)

    @OptIn(ExperimentalCoroutinesApi::class)
    val auditIssuesFlow: Flow<List<AuditIssue>> = auditOwnerFlow.flatMapLatest { owner ->
        if (owner == null) flowOf(emptyList()) else dao.getAuditIssuesFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val jobPostingsFlow: Flow<List<TargetJobPosting>> = auditOwnerFlow.flatMapLatest { owner ->
        dao.visibleJobPostings(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val jobMatchesFlow: Flow<List<JobMatchResult>> = auditOwnerFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getJobMatchesFlow(uid)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val jobApplicationsFlow: Flow<List<JobApplication>> = userIdFlow.flatMapLatest { uid ->
        val owner = uid?.takeIf { it.isNotBlank() } ?: offlineCareerOwner
        if (owner == null) flowOf(emptyList()) else dao.getJobApplicationsFlow(owner)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val codingChallengesFlow: Flow<List<CodingChallenge>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getCodingChallengesFlow(uid)
    }
    val peerMatchesFlow: Flow<List<PeerMatch>> = dao.getPeerMatchesFlow()
    @OptIn(ExperimentalCoroutinesApi::class)
    val skillSprintsFlow: Flow<List<SkillSprint>> = userIdFlow.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else dao.getSkillSprintsFlow(uid)
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    val opportunitiesFlow: Flow<List<CareerOpportunity>> = auditOwnerFlow.flatMapLatest { owner ->
        if (owner.isNullOrBlank() || owner == "legacy_user") flowOf(emptyList()) else dao.getOpportunitiesFlow(owner)
    }

    suspend fun initializeDefaultDataIfEmpty(userId: String? = null) = withContext(Dispatchers.IO) {
        val uid = userId ?: currentUid()
        val existingProfile = dao.getUserProfile(uid)
        if (existingProfile == null && uid.isNotBlank() && uid != "legacy_user") {
            val initialProfile = UserProfile(id = uid, readinessScore = null)
            dao.insertOrUpdateProfile(initialProfile)

            // Calculate initial matches for preset jobs
            JobMatcherEngine.PRESET_JOB_POSTINGS.forEach { job ->
                val match = JobMatcherEngine.evaluateJobMatch(
                    jobPosting = job,
                    userProfile = initialProfile,
                    skills = dao.getUserSkills(uid),
                    projects = dao.getProjects(uid),
                    latestResume = null
                ).copy(userId = uid)
                dao.insertJobMatchResult(match)
            }

            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = uid,
                    eventName = "User Initialized",
                    detail = "Initialized clean user profile and job benchmarks for account $uid."
                )
            )
        }

        // Each account gets its own progress rows for the shared curated learning catalog.
        val existingResources = dao.getLearningResources(uid)
        if (uid.isNotBlank() && uid != "legacy_user" && existingResources.isEmpty()) {
            val learningList = listOf(
                LearningResource(
                    title = "Mastering Distributed Systems & Consistency Patterns",
                    provider = "O'Reilly & Martin Kleppmann",
                    url = "https://dataintensive.net",
                    category = "Architecture",
                    skillTags = "Distributed Systems, Raft, Consensus, Partition Tolerance",
                    estimatedMinutes = 120,
                    difficulty = "Advanced",
                    resourceType = "Article",
                    status = "NOT_STARTED",
                    progressPercent = 0,
                    contentSummary = "Deep dive into CAP theorem trade-offs, Paxos vs Raft consensus algorithms, linearizability vs serializability, and distributed transaction isolation levels like 2PC and Saga orchestrators.",
                    quizQuestion = "Under the CAP theorem, when a network partition occurs in a distributed database, what fundamental trade-off must the system make?",
                    quizOptions = "Must choose between Consistency (returning errors/waiting) or Availability (returning stale data)|Sacrifice Partition Tolerance to gain infinite throughput|Automatically elect a single master node across the globe without delay|Disable write replication until all servers reboot",
                    quizCorrectIndex = 0,
                    isCompleted = false
                ),
                LearningResource(
                    title = "Modern Android Architecture & Reactive State Management",
                    provider = "Google & Android Developers",
                    url = "https://developer.android.com/topic/architecture",
                    category = "Mobile",
                    skillTags = "Jetpack Compose, StateFlow, Coroutines, UDF",
                    estimatedMinutes = 90,
                    difficulty = "Intermediate",
                    resourceType = "Documentation",
                    status = "NOT_STARTED",
                    progressPercent = 0,
                    contentSummary = "Architecting robust Android applications using Unidirectional Data Flow (UDF), ViewModel lifecycle coroutines, Room persistence, and declarative UI composition patterns.",
                    quizQuestion = "Why is StateFlow preferred over LiveData in modern Kotlin-first Android Jetpack Compose architectures?",
                    quizOptions = "StateFlow provides native coroutine Flow operators, strict initial state, and seamless Compose state collection without Android framework lifecycle coupling|LiveData consumes 10x more battery power during background execution|StateFlow bypasses the Android Main Thread and renders directly to GPU hardware|StateFlow is only supported in legacy XML layouts",
                    quizCorrectIndex = 0,
                    isCompleted = false
                ),
                LearningResource(
                    title = "PostgreSQL Indexing Internals: B-Tree, GIN & GiST Under Load",
                    provider = "PostgreSQL Global Development Group",
                    url = "https://www.postgresql.org/docs/current/indexes.html",
                    category = "Databases",
                    skillTags = "PostgreSQL, Indexing, Query Optimization, EXPLAIN ANALYZE",
                    estimatedMinutes = 60,
                    difficulty = "Advanced",
                    resourceType = "Deep Dive",
                    status = "NOT_STARTED",
                    progressPercent = 0,
                    contentSummary = "Comprehensive exploration of PostgreSQL internal index structures. How query planner leverages bitmap index scans, composite indexes, and index-only scans to eliminate sequential heap scans.",
                    quizQuestion = "What index type in PostgreSQL is specifically optimized for composite JSONB attributes and full-text search token arrays?",
                    quizOptions = "GIN (Generalized Inverted Index)|Standard B-Tree Index|Hash Index|BRIN Index",
                    quizCorrectIndex = 0,
                    isCompleted = false
                ),
                LearningResource(
                    title = "Docker & Multi-Stage Builds for Minimal Attack Surface",
                    provider = "Docker Documentation",
                    url = "https://docs.docker.com/build/building/multi-stage/",
                    category = "DevOps",
                    skillTags = "Docker, Container Security, Alpine, CI/CD",
                    estimatedMinutes = 45,
                    difficulty = "Beginner",
                    resourceType = "Hands-on Guide",
                    status = "NOT_STARTED",
                    progressPercent = 0,
                    contentSummary = "Practical guide to reducing container image footprint by separating build-time dependencies from production runtimes using scratch/distroless base images.",
                    quizQuestion = "What is the primary operational benefit of using multi-stage Docker builds?",
                    quizOptions = "Eliminates build tooling, compiler SDKs, and intermediate artifacts from the final production container image|Forces containers to run with elevated root privileges automatically|Doubles the build speed by skipping layer checksum verifications|Compresses container memory usage dynamically at runtime",
                    quizCorrectIndex = 0,
                    isCompleted = false
                ),
                LearningResource(
                    title = "OAuth 2.1 & PKCE Authentication Flows in Mobile Applications",
                    provider = "IETF & Auth0 Security",
                    url = "https://oauth.net/2/pkce/",
                    category = "Security",
                    skillTags = "OAuth2, PKCE, Cryptography, Mobile Security",
                    estimatedMinutes = 75,
                    difficulty = "Intermediate",
                    resourceType = "Specification",
                    status = "NOT_STARTED",
                    progressPercent = 0,
                    contentSummary = "Security best practices for mobile client authentication. Why client secrets cannot be securely stored on mobile devices and how Proof Key for Code Exchange (PKCE) prevents authorization code interception.",
                    quizQuestion = "Why does OAuth 2.1 mandate the PKCE (Proof Key for Code Exchange) flow for public mobile and single-page clients?",
                    quizOptions = "Public clients cannot securely maintain a client secret, and PKCE dynamically binds authorization codes to the requesting client using a cryptographic code verifier|PKCE removes the need for HTTPS encryption across network sockets|PKCE allows authentication without any user interaction or password entry|PKCE automatically logs the user into all third-party services permanently",
                    quizCorrectIndex = 0,
                    isCompleted = false
                )
            )
            dao.insertLearningResources(assignLearningResourcesToUser(uid, learningList))
        }

        val existingPostings = dao.getJobPostings()
        if (existingPostings.isEmpty()) {
            dao.insertJobPostings(JobMatcherEngine.PRESET_JOB_POSTINGS)
        }

        if (uid.isNotBlank() && uid != "legacy_user" && dao.getSkillSprints(uid).isEmpty()) {
            val userSprints = BenchmarkCatalog.INITIAL_SKILL_SPRINTS.map { template ->
                template.copy(id = skillSprintIdForUser(uid, template.id), userId = uid)
            }
            dao.insertSkillSprints(userSprints)
        }

        if (uid.isNotBlank() && uid != "legacy_user") {
            val initialChallengeSeedId = BenchmarkCatalog.INITIAL_CODING_CHALLENGES.firstOrNull()?.id
            val scopedSeedId = initialChallengeSeedId?.let { codingChallengeIdForUser(uid, it) }
            val existingSeed = dao.getCodingChallenges(uid).firstOrNull { it.id == scopedSeedId }
            if (shouldSeedInitialCodingChallenges(scopedSeedId, existingSeed)) {
                val userChallenges = BenchmarkCatalog.INITIAL_CODING_CHALLENGES.map { template ->
                    template.copy(id = codingChallengeIdForUser(uid, template.id), userId = uid)
                }
                dao.insertCodingChallenges(userChallenges)
            }
        }

        val existingOpps = dao.getAllOpportunities(uid)
        if (uid.isNotBlank() && uid != "legacy_user" && existingOpps.isEmpty()) {
            dao.insertOpportunities(assignOpportunitiesToUser(uid, BenchmarkCatalog.INITIAL_OPPORTUNITIES))
        }

        dao.clearDummyPeerMatches()
    }

    suspend fun recalibrateAudit(userId: String? = null): AuditScoreSummary = withContext(Dispatchers.IO) {
        val uid = userId ?: currentAuditOwner() ?: return@withContext AuditScoreSummary()
        val profile = dao.getUserProfile(uid)
        val skills = dao.getUserSkills(uid)
        val projects = dao.getProjects(uid)
        val latestResume = dao.getLatestResumeAudit(uid)
        val interviewAnswers = dao.getAllInterviewAnswers(uid)
        val integrations = dao.getIntegrations(uid)

        dao.refreshAuditIssues(uid) { existingIssues ->
            AuditEngine.evaluateCandidate(
                profile = profile,
                skills = skills,
                projects = projects,
                latestResume = latestResume,
                interviewAnswers = interviewAnswers,
                integrations = integrations,
                existingIssues = existingIssues
            )
        }
    }

    suspend fun updateAuditIssueStatus(issueId: String, newStatus: String, expectedOwner: String): Boolean =
        withContext(Dispatchers.IO) {
            val uid = currentAuditOwner()
            if (uid != expectedOwner) return@withContext false
            val issue = dao.getAuditIssue(issueId, expectedOwner) ?: return@withContext false
            val updated = dao.setAuditIssueStatus(issueId, expectedOwner, newStatus, System.currentTimeMillis())
            if (updated == 0) return@withContext false
            recalibrateAudit(expectedOwner)
            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = expectedOwner,
                    eventName = "Audit Issue Status Updated",
                    detail = "${issue.title} -> $newStatus"
                )
            )
            true
        }

    suspend fun storeAuthenticatedProfileIdentity(
        expectedUid: String,
        displayName: String?,
        email: String?
    ): Boolean = withContext(Dispatchers.IO) {
        if (expectedUid.isBlank() || userIdProvider() != expectedUid) return@withContext false
        dao.updateAuthenticatedProfileIdentity(expectedUid, displayName, email)
        userIdProvider() == expectedUid
    }

    /** Merge the same way for PDF and paste. Never upsert a resume mention over a rated skill. */
    suspend fun importResume(
        parsed: ParsedResumeData,
        filename: String,
        expectedOwner: String,
        fromPdf: Boolean
    ): ResumeAudit = withContext(Dispatchers.IO) {
        require(expectedOwner == currentProfileOwner()) { "The profile workspace changed." }
        require(parsed.rawText.isNotBlank()) { "No resume text to import." }
        // Model-generated fields can be previewed, but only source evidence fills profile gaps.
        val facts = if (parsed.aiParsed) ResumeParser.parseResumeText(parsed.rawText) else parsed
        val skills = ResumeParser.supportedSkills(parsed.rawText, parsed.skillsDetected).map { name ->
            UserSkill(
                userId = expectedOwner,
                skillName = name,
                category = if (fromPdf) "PDF Extracted" else "Imported Skills",
                proficiencyLevel = 1, // Lowest supported level until the user rates it.
                verified = false,
                source = if (fromPdf) "pdf_parsed" else "resume_parsed"
            )
        }
        val profile = dao.mergeResumeDetails(expectedOwner, skills) { saved ->
            require(expectedOwner == currentProfileOwner()) { "The profile workspace changed." }
            facts.fillMissingProfileFields(saved)
        }
        recalibrateSkillGaps(profile.targetRole, expectedOwner)
        analyzeResumeText(parsed.rawText, filename, expectedOwner)
    }

    suspend fun updateProfile(profile: UserProfile) = withContext(Dispatchers.IO) {
        val uid = requireNotNull(currentProfileOwner()) { "Sign in to save a profile on this installation." }
        require(profile.id == uid) { "The profile workspace changed. Reopen the active profile before saving." }
        val userProfile = profile
        dao.insertOrUpdateProfile(userProfile)
        recalibrateSkillGaps(userProfile.targetRole, uid)
        recalibrateAudit(uid)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Profile Updated",
                detail = "Target role set to ${userProfile.targetRole}"
            )
        )
    }

    suspend fun recalibrateSkillGaps(targetRole: String, userId: String? = null) = withContext(Dispatchers.IO) {
        val uid = userId ?: currentProfileOwner() ?: return@withContext
        val benchmarks = BenchmarkCatalog.ROLE_BENCHMARKS[targetRole]
        if (targetRole.isBlank() || benchmarks.isNullOrEmpty()) {
            dao.clearSkillGaps(uid)
            dao.getUserProfile(uid)?.let { if (it.readinessScore != null) dao.insertOrUpdateProfile(it.copy(readinessScore = null)) }
            return@withContext
        }
        val userSkills = dao.getUserSkills(uid).associateBy { it.skillName.lowercase() }

        var totalWeight = 0f
        var earnedWeight = 0f
        val newGaps = mutableListOf<SkillGap>()

        for (bench in benchmarks) {
            totalWeight += bench.weight
            val userSkill = userSkills[bench.skill.lowercase()]
            val currentLevel = userSkill?.proficiencyLevel ?: 0
            val gap = max(0, bench.requiredLevel - currentLevel)

            val factor = min(1f, currentLevel.toFloat() / bench.requiredLevel.toFloat())
            earnedWeight += factor * bench.weight

            val priority = when {
                gap >= 3 -> "high"
                gap >= 2 -> "high"
                gap == 1 -> "medium"
                else -> "low"
            }

            val recommendation = when {
                gap >= 2 -> "Critical prerequisite for $targetRole. Complete focused system design projects and code labs."
                gap == 1 -> "Refine practical knowledge, performance profiling, and write end-to-end integration tests."
                else -> "Meets benchmark. Continue maintaining mastery through active code reviews."
            }

            newGaps.add(
                SkillGap(
                    userId = uid,
                    targetRole = targetRole,
                    skillName = bench.skill,
                    category = bench.category,
                    requiredLevel = bench.requiredLevel,
                    currentLevel = currentLevel,
                    gapScore = gap * 20,
                    priority = priority,
                    recommendation = recommendation
                )
            )
        }

        dao.clearSkillGaps(uid)
        dao.insertSkillGaps(newGaps)

        val hasEvidence = benchmarks.any { userSkills.containsKey(it.skill.lowercase()) }
        val score = if (totalWeight > 0 && hasEvidence) ((earnedWeight / totalWeight) * 100f).roundToInt() else null
        val currentProfile = dao.getUserProfile(uid) ?: UserProfile(id = uid)
        dao.insertOrUpdateProfile(currentProfile.copy(readinessScore = score, targetRole = targetRole))

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Skill Calibration Completed",
                detail = if (score != null) "Calibrated readiness score: $score% for $targetRole" else "Readiness not evaluated for $targetRole"
            )
        )
    }

    suspend fun addOrUpdateUserSkill(skill: UserSkill, expectedOwner: String? = currentProfileOwner()) = withContext(Dispatchers.IO) {
        val uid = requireNotNull(expectedOwner) { "Sign in to save skills on this installation." }
        require(uid == currentProfileOwner()) { "The skill workspace changed before saving." }
        require(skill.id == 0L || skill.userId == uid) { "The skill belongs to another workspace." }
        val userSkill = skill.copy(userId = uid)
        dao.upsertOwnedUserSkill(uid, userSkill)
        val profile = dao.getUserProfile(uid)
        if (profile != null) {
            recalibrateSkillGaps(profile.targetRole, uid)
        }
        recalibrateAudit(uid)
    }

    suspend fun deleteUserSkill(skill: UserSkill) = withContext(Dispatchers.IO) {
        val uid = requireNotNull(currentProfileOwner()) { "No active skill workspace." }
        require(skill.userId == uid) { "The skill belongs to another workspace." }
        require(dao.deleteOwnedUserSkill(skill.id, uid) > 0) { "Skill not found in the active workspace." }
        val profile = dao.getUserProfile(uid)
        if (profile != null) {
            recalibrateSkillGaps(profile.targetRole, uid)
        }
        recalibrateAudit(uid)
    }

    suspend fun generateRoadmapForRole(targetRole: String, userId: String? = null) = withContext(Dispatchers.IO) {
        val uid = userId ?: currentUid()
        val gaps = dao.getSkillGaps(uid)
        val highPriority = gaps.filter { it.priority == "high" }
        val mediumPriority = gaps.filter { it.priority == "medium" }

        val items = mutableListOf<RoadmapItem>()
        var order = 0

        // Phase 1: Core Deficiencies & Foundations
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 1,
                phaseTitle = "Foundations & High-Priority Skill Elevation",
                title = "Deep-dive Core Architecture & Hands-on Lab",
                description = "Master fundamental paradigms and close key proficiency gaps for ${highPriority.firstOrNull()?.skillName ?: "Core Languages"}.",
                category = "Skill Mastery",
                estimatedHours = 6.0f,
                orderIndex = ++order,
                isCompleted = false
            )
        )
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 1,
                phaseTitle = "Foundations & High-Priority Skill Elevation",
                title = "Database Indexing & Schema Tuning Exercise",
                description = "Design optimized relational models, measure query execution plans, and implement connection pooling.",
                category = "Databases",
                estimatedHours = 4.5f,
                orderIndex = ++order,
                isCompleted = false
            )
        )

        // Phase 2: Production Systems & Scalability
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 2,
                phaseTitle = "Production Systems, Scalability & Architecture",
                title = "Build Distributed Microservice with Caching & PubSub",
                description = "Implement an event-driven service utilizing Redis caching, idempotent endpoints, and asynchronous queue workers.",
                category = "System Architecture",
                estimatedHours = 10.0f,
                orderIndex = ++order,
                isCompleted = false
            )
        )
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 2,
                phaseTitle = "Production Systems, Scalability & Architecture",
                title = "Containerization & Automated CI/CD Pipeline",
                description = "Configure multi-stage Docker builds, GitHub Actions CI workflow, and automated test coverage thresholds.",
                category = "DevOps & Cloud",
                estimatedHours = 5.0f,
                orderIndex = ++order,
                isCompleted = false
            )
        )

        // Phase 3: Capstone Proof & Interview Calibration
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 3,
                phaseTitle = "Production Capstone & Interview Calibration",
                title = "Full-Scale Capstone Project with Real Telemetry",
                description = "Deploy a production-grade application featuring real database persistence, observability metrics, and comprehensive unit tests.",
                category = "Portfolio Proof",
                estimatedHours = 12.0f,
                orderIndex = ++order,
                isCompleted = false
            )
        )
        items.add(
            RoadmapItem(
                userId = uid,
                phaseNumber = 3,
                phaseTitle = "Production Capstone & Interview Calibration",
                title = "System Design & Technical Articulation Mock Interview",
                description = "Simulate technical phone screens, practice structured verbal responses, and calibrate rubric scores to >85%.",
                category = "Interview Prep",
                estimatedHours = 4.0f,
                orderIndex = ++order,
                isCompleted = false
            )
        )

        val roadmapId = UUID.randomUUID().toString()
        val total = items.size
        val completed = items.count { it.isCompleted }
        val percent = if (total > 0) (completed.toFloat() / total.toFloat()) * 100f else 0f

        val roadmap = Roadmap(
            id = roadmapId,
            userId = uid,
            title = "3-Phase Trajectory for $targetRole",
            targetRole = targetRole,
            summary = "Structured progression addressing ${highPriority.size} high-priority gap areas and building production portfolio proof.",
            totalTasks = total,
            completedTasks = completed,
            progressPercent = percent,
            status = "in_progress"
        )
        // Keep previous roadmaps as history; active-roadmap queries select the newest inserted row.
        dao.insertOrUpdateRoadmap(roadmap)

        val userItems = items.map { it.copy(userId = uid, roadmapId = roadmapId) }
        // Preserve tasks attached to older roadmaps; insert only this roadmap's new tasks.
        dao.insertRoadmapItems(userItems)

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Roadmap Generated",
                detail = "Created 3-phase progression with $total milestones."
            )
        )
    }

    suspend fun toggleRoadmapItem(itemId: Long) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        val items = dao.getRoadmapItems(uid)
        val target = items.find { it.id == itemId } ?: return@withContext
        val updated = target.copy(
            isCompleted = !target.isCompleted,
            completedAt = if (!target.isCompleted) System.currentTimeMillis() else null
        )
        dao.updateRoadmapItem(updated)

        val updatedItems = dao.getRoadmapItems(uid)
        val total = updatedItems.size
        val completed = updatedItems.count { it.isCompleted }
        val percent = if (total > 0) (completed.toFloat() / total.toFloat()) * 100f else 0f

        val roadmap = dao.getActiveRoadmap(uid)
        if (roadmap != null) {
            dao.insertOrUpdateRoadmap(
                roadmap.copy(
                    completedTasks = completed,
                    progressPercent = percent,
                    status = if (completed == total && total > 0) "completed" else "in_progress"
                )
            )
        }

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Roadmap Task Toggled",
                detail = "${target.title} -> ${if (updated.isCompleted) "Completed" else "Incomplete"}"
            )
        )
    }

    suspend fun analyzeResumeText(
        rawText: String,
        filename: String,
        expectedOwner: String? = currentAuditOwner(),
        sourceAuditId: Long? = null
    ): ResumeAudit = withContext(Dispatchers.IO) {
        val uid = requireNotNull(expectedOwner) { "Sign in before saving resume analysis." }
        require(uid == currentAuditOwner()) { "The resume workspace changed before saving." }
        val lower = skillEvidenceText(rawText)
        val profile = dao.getUserProfile(uid)
        val targetRole = profile?.targetRole ?: "Full Stack Engineer"

        val detectedSkills = mutableListOf<String>()
        val allPossibleSkills = listOf(
            "Kotlin", "Java", "Python", "TypeScript", "JavaScript", "React", "Jetpack Compose",
            "Node.js", "Express", "PostgreSQL", "MySQL", "MongoDB", "Redis", "Docker", "Kubernetes",
            "AWS", "GCP", "CI/CD", "Git", "System Design", "Microservices", "REST APIs", "GraphQL",
            "Room", "Coroutines", "Flow", "Retrofit", "Unit Testing", "TDD", "Agile"
        )

        for (skill in allPossibleSkills) {
            if (JobMatcherEngine.containsKeyword(lower, skill)) {
                detectedSkills.add(skill)
            }
        }

        val hasMetrics = ResumeEvidence.hasMeasurement(rawText)
        val hasActionVerbs = ResumeEvidence.startsWithAction(rawText)

        val wordCount = rawText.split(Regex("\\s+")).count { it.isNotBlank() }

        // Scores calculation
        val impactScore = if (hasMetrics && hasActionVerbs) 88 else if (hasMetrics || hasActionVerbs) 74 else 58
        val brevityScore = when {
            wordCount in 250..650 -> 92
            wordCount in 150..900 -> 78
            else -> 62
        }
        val styleScore = if (rawText.length > 200) 85 else 60
        val keywordMatchScore = min(95, max(50, detectedSkills.size * 9))
        val overallScore = ((impactScore * 0.35f) + (brevityScore * 0.25f) + (styleScore * 0.15f) + (keywordMatchScore * 0.25f)).roundToInt()

        val strengths = buildList {
            if (hasMetrics) add("Found a number with a unit or currency. Check what it measures.")
            if (hasActionVerbs) add("An action verb starts a line.")
            if (detectedSkills.size >= 5) add("High technical keyword density matching $targetRole profiles")
            if (wordCount in 250..700) add("Concise page length and digestible narrative structure")
        }.joinToString("\n")

        val weaknesses = buildList {
            if (!hasMetrics) add("No measurement detected. Add a count, time or percentage only if you measured it.")
            if (detectedSkills.size < 5) add("Missing key modern industry buzzwords for $targetRole")
            if (wordCount < 200) add("Resume text appears overly brief or sparse in architectural detail")
            if (!lower.contains("system design") && !lower.contains("architecture")) add("Needs explicit callouts to system design, scalability, or code ownership")
        }.joinToString("\n")

        val recommendations = buildList {
            add("Adopt the Google XYZ formula: 'Accomplished [X] as measured by [Y], by doing [Z]'")
            add("Incorporate top keywords from target job descriptions ($targetRole)")
            add("Feature your production portfolio project GitHub links prominently in the header")
            add("Highlight unit & integration testing methodology (e.g. TDD, 85%+ coverage)")
        }.joinToString("\n")

        val audit = ResumeAudit(
            userId = uid,
            filename = filename,
            targetRole = targetRole,
            overallScore = overallScore,
            impactScore = impactScore,
            brevityScore = brevityScore,
            styleScore = styleScore,
            skillsDetected = detectedSkills.joinToString(", "),
            strengths = strengths,
            weaknesses = weaknesses,
            recommendations = recommendations,
            rawText = rawText
        )

        require(uid == currentAuditOwner()) { "The resume workspace changed before saving." }
        if (sourceAuditId == null) dao.insertResumeAudit(audit)
        else dao.insertResumeRevision(sourceAuditId, audit)
        recalibrateAudit(uid)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Resume Analyzed",
                detail = "Deterministic resume fit estimate calculated: $overallScore/100"
            )
        )
        audit
    }

    suspend fun startInterviewSession(roleTarget: String, difficulty: String): InterviewSession = withContext(Dispatchers.IO) {
        val uid = currentCareerStorageOwner()
        val sessionId = UUID.randomUUID().toString()
        val session = InterviewSession(
            id = sessionId,
            userId = uid,
            roleTarget = roleTarget,
            difficulty = difficulty,
            status = "in_progress",
            totalQuestions = BenchmarkCatalog.INTERVIEW_QUESTIONS.size,
            completedQuestions = 0,
            overallScore = 0,
            feedbackSummary = "Interview session in progress."
        )
        dao.insertOrUpdateInterview(session)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Mock Interview Started",
                detail = "Started $difficulty interview for $roleTarget"
            )
        )
        session
    }

    suspend fun submitInterviewAnswer(
        sessionId: String,
        questionIndex: Int,
        answerText: String
    ): InterviewAnswer = withContext(Dispatchers.IO) {
        val uid = currentCareerStorageOwner()
        val question = BenchmarkCatalog.INTERVIEW_QUESTIONS[questionIndex]
        val (practiceIndicator, matchedKeywords) = calculateInterviewPracticeIndicator(answerText, question.keywords)
        val wordCount = answerText.trim().split(Regex("\\s+")).count { it.isNotBlank() }

        val feedback = "Offline practice indicator only — not an AI evaluation or expert grade. " +
            "It detected $matchedKeywords of " + question.keywords.distinct().size + " question keywords across $wordCount words. " +
            "Keyword presence and answer length do not establish technical correctness, clarity, or job readiness."
        val improvement = "Use the question rubric to review missing concepts, trade-offs and failure cases. Ask a qualified reviewer to validate technical correctness."

        val answer = InterviewAnswer(
            userId = uid,
            interviewId = sessionId,
            questionNumber = questionIndex + 1,
            questionText = question.questionText,
            category = question.category,
            difficulty = question.difficulty,
            rubric = question.rubric,
            answerText = answerText,
            score = practiceIndicator,
            clarityScore = 0,
            technicalScore = 0,
            feedback = feedback,
            suggestedImprovement = improvement
        )

        dao.saveInterviewAnswerOnce(answer, startingSession = null, finishesConversation = false).first
    }

    suspend fun getNextBestAction(): NextBestAction = withContext(Dispatchers.IO) {
        val uid = currentAuditOwner()
        val profile = uid?.let { dao.getUserProfile(it) }
        if (uid == null || profile == null || profile.targetRole.isBlank()) {
            return@withContext NextBestAction(
                actionId = "nba_onboarding",
                title = "Define Target Role & Objectives",
                category = "Onboarding",
                whyItMatters = "Career Hub requires your target role to calibrate readiness scores and personalized roadmaps.",
                evidence = "Target role is currently unset.",
                estimatedMinutes = 2,
                priority = "urgent",
                targetRoute = "profile",
                ctaText = "Set Role"
            )
        }

        // Check for highest-impact unresolved red flag / demerit in Audit
        val auditIssues = dao.getAuditIssues(uid).filter { it.status != "RESOLVED" }
        val topRedFlag = auditIssues.firstOrNull { it.severity == "CRITICAL" }
            ?: auditIssues.firstOrNull { it.severity == "HIGH" }

        if (topRedFlag != null) {
            val penaltyAbs = kotlin.math.abs(topRedFlag.scoreImpact)
            return@withContext NextBestAction(
                actionId = "nba_audit_${topRedFlag.id}",
                title = "Resolve Red Flag: ${topRedFlag.title}",
                category = topRedFlag.category,
                whyItMatters = "Eliminates a $penaltyAbs-point demerit deduction and validates evidence for ${profile.targetRole}.",
                evidence = topRedFlag.evidence,
                estimatedMinutes = when (topRedFlag.estimatedEffort) {
                    "15 minutes" -> 15
                    "30 minutes" -> 30
                    "45 minutes" -> 45
                    else -> 60
                },
                priority = if (topRedFlag.severity == "CRITICAL") "urgent" else "high",
                targetRoute = topRedFlag.targetRoute,
                ctaText = topRedFlag.ctaText
            )
        }

        val gaps = dao.getSkillGaps(uid)
        if (gaps.isEmpty()) {
            return@withContext NextBestAction(
                actionId = "nba_skill_gap",
                title = "Calibrate Skill Readiness for ${profile.targetRole}",
                category = "Skill Calibration",
                whyItMatters = "Determines the technical competencies required by top employers and pinpoints elevation areas.",
                evidence = "No skill gap assessment recorded for current target role.",
                estimatedMinutes = 2,
                priority = "urgent",
                targetRoute = "career",
                ctaText = "Run Analysis"
            )
        }

        val roadmap = dao.getActiveRoadmap(uid)
        if (roadmap == null) {
            return@withContext NextBestAction(
                actionId = "nba_roadmap",
                title = "Generate 3-Phase Career Roadmap",
                category = "Roadmap",
                whyItMatters = "Translates identified skill gaps into step-by-step actionable milestone deliverables.",
                evidence = "Skill gaps identified and ready for roadmap synthesis.",
                estimatedMinutes = 2,
                priority = "high",
                targetRoute = "roadmap",
                ctaText = "Generate Roadmap"
            )
        }

        val items = dao.getRoadmapItems(uid)
        val nextTask = items.find { !it.isCompleted }
        if (nextTask != null) {
            return@withContext NextBestAction(
                actionId = "nba_task_${nextTask.id}",
                title = nextTask.title,
                category = "Roadmap Milestone",
                whyItMatters = "Fulfills Phase ${nextTask.phaseNumber} requirements: ${nextTask.phaseTitle}.",
                evidence = "Estimated duration: ${nextTask.estimatedHours}h in ${nextTask.category}.",
                estimatedMinutes = (nextTask.estimatedHours * 60).roundToInt(),
                priority = "high",
                targetRoute = "roadmap",
                ctaText = "View Task"
            )
        }

        return@withContext NextBestAction(
            actionId = "nba_interview",
            title = "Practice AI Mock Interview",
            category = "Interview Readiness",
            whyItMatters = "Sharpen real-time technical articulation and system design responses under simulated pressure.",
            evidence = "Ready for senior technical assessment calibration.",
            estimatedMinutes = 15,
            priority = "high",
            targetRoute = "interview",
            ctaText = "Start Interview"
        )
    }

    // Projects CRUD
    suspend fun addProject(project: PortfolioProject) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        dao.insertProject(project.copy(userId = uid))
        recalibrateAudit(uid)
    }

    suspend fun updateProject(project: PortfolioProject) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        dao.updateProject(project.copy(userId = uid))
        recalibrateAudit(uid)
    }

    suspend fun deleteProject(project: PortfolioProject) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        dao.deleteProject(project)
        recalibrateAudit(uid)
    }

    // ==========================================
    // REAL LEARNING RESOURCE WORKFLOW
    // ==========================================
    suspend fun startLearningResource(resourceId: Long) = withContext(Dispatchers.IO) {
        val resource = dao.getLearningResource(resourceId, currentUid()) ?: return@withContext
        val now = System.currentTimeMillis()
        val updated = resource.copy(
            status = "IN_PROGRESS",
            startedAt = resource.startedAt ?: now,
            lastStudiedAt = now,
            progressPercent = max(15, resource.progressPercent),
            isCompleted = false
        )
        dao.updateLearningResource(updated)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = currentUid(),
                eventName = "Learning Started",
                detail = "Started '${resource.title}' (${resource.provider})"
            )
        )
    }

    suspend fun updateLearningProgress(
        resourceId: Long,
        additionalMinutes: Int,
        newProgressPercent: Int,
        userNotes: String
    ) = withContext(Dispatchers.IO) {
        val resource = dao.getLearningResource(resourceId, currentUid()) ?: return@withContext
        val now = System.currentTimeMillis()
        val totalMinutes = resource.studyMinutesSpent + max(0, additionalMinutes)
        val cappedPercent = if (resource.status == "COMPLETED") 100 else newProgressPercent.coerceIn(0, 95)
        val updated = resource.copy(
            status = if (resource.status == "NOT_STARTED") "IN_PROGRESS" else resource.status,
            startedAt = resource.startedAt ?: now,
            lastStudiedAt = now,
            studyMinutesSpent = totalMinutes,
            progressPercent = cappedPercent,
            notes = userNotes.ifBlank { resource.notes }
        )
        dao.updateLearningResource(updated)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = currentUid(),
                eventName = "Learning Progress Logged",
                detail = "${resource.title}: $cappedPercent% (${totalMinutes}m logged)"
            )
        )
    }

    suspend fun verifyAndCompleteLearning(
        resourceId: Long,
        selectedQuizIndex: Int,
        userNotes: String
    ): Boolean = withContext(Dispatchers.IO) {
        val resource = dao.getLearningResource(resourceId, currentUid()) ?: return@withContext false
        val isQuizCorrect = selectedQuizIndex == resource.quizCorrectIndex

        if (isQuizCorrect) {
            val now = System.currentTimeMillis()
            val updated = resource.copy(
                status = "COMPLETED",
                isCompleted = true,
                progressPercent = 100,
                completedAt = now,
                lastStudiedAt = now,
                studyMinutesSpent = max(resource.studyMinutesSpent, resource.estimatedMinutes),
                notes = userNotes.ifBlank { resource.notes }
            )
            dao.updateLearningResource(updated)
            recalibrateAudit()

            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = currentUid(),
                    eventName = "Learning Progress Updated",
                    detail = "User marked '${resource.title}' complete (+${resource.estimatedMinutes}m self-reported learning credit)"
                )
            )
            return@withContext true
        } else {
            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = currentUid(),
                    eventName = "Comprehension Check Attempted",
                    detail = "Quiz attempt incorrect for '${resource.title}'. Review required."
                )
            )
            return@withContext false
        }
    }

    suspend fun resetLearningResource(resourceId: Long) = withContext(Dispatchers.IO) {
        val resource = dao.getLearningResource(resourceId, currentUid()) ?: return@withContext
        val updated = resource.copy(
            status = "NOT_STARTED",
            progressPercent = 0,
            startedAt = null,
            completedAt = null,
            lastStudiedAt = null,
            studyMinutesSpent = 0,
            isCompleted = false
        )
        dao.updateLearningResource(updated)
        recalibrateAudit()
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = currentUid(),
                eventName = "Learning Module Reset",
                detail = "Reset progress for '${resource.title}'"
            )
        )
    }

    suspend fun toggleLearningCompleted(resource: LearningResource) = withContext(Dispatchers.IO) {
        if (resource.isCompleted || resource.status == "COMPLETED") {
            resetLearningResource(resource.id)
        } else {
            startLearningResource(resource.id)
        }
    }

    // ==========================================
    // REAL GITHUB INTEGRATION & API TELEMETRY
    // ==========================================
    suspend fun validateAndConnectGitHub(username: String): GitHubValidationResult = withContext(Dispatchers.IO) {
        val uid = currentUid()
        val trimmed = username.trim()
        if (trimmed.isBlank()) {
            val errResult = GitHubValidationResult.Error(400, "Please enter a valid GitHub username.")
            return@withContext errResult
        }

        // Set state to CHECKING
        val existing = dao.getIntegration("github", uid) ?: IntegrationAccount(provider = "github", userId = uid)
        dao.insertOrUpdateIntegration(
            existing.copy(
                userId = uid,
                username = trimmed,
                connectionStatus = "CHECKING",
                errorMessage = ""
            )
        )

        val apiResult = GitHubApiClient.fetchGitHubProfileAndRepos(trimmed)

        when (apiResult) {
            is GitHubValidationResult.Success -> {
                val profile = apiResult.profile
                val topReposJson = buildTopReposJson(profile.topRepos)
                val detailsString = "${profile.publicRepos} public repos • ${profile.followers} followers • ${profile.topRepos.size} recent active repos"

                val connectedAccount = IntegrationAccount(
                    provider = "github",
                    userId = uid,
                    username = profile.username,
                    connectionStatus = "CONNECTED",
                    isConnected = true,
                    lastSyncedAt = System.currentTimeMillis(),
                    avatarUrl = profile.avatarUrl,
                    displayName = profile.displayName,
                    publicReposCount = profile.publicRepos,
                    followersCount = profile.followers,
                    followingCount = profile.following,
                    publicGistsCount = profile.publicGists,
                    bio = profile.bio,
                    company = profile.company,
                    location = profile.location,
                    topRepositoriesJson = topReposJson,
                    details = detailsString,
                    errorMessage = ""
                )
                dao.insertOrUpdateIntegration(connectedAccount)
                recalibrateAudit(uid)

                dao.insertAnalyticsEvent(
                    AnalyticsEvent(
                        userId = uid,
                        eventName = "GitHub Connected",
                        detail = "Verified GitHub account '${profile.username}' (${profile.publicRepos} repos, ${profile.followers} followers)"
                    )
                )
            }
            is GitHubValidationResult.UserNotFound -> {
                val notFoundAccount = IntegrationAccount(
                    provider = "github",
                    userId = uid,
                    username = trimmed,
                    connectionStatus = "NOT_FOUND",
                    isConnected = false,
                    errorMessage = apiResult.message,
                    details = "User '$trimmed' not found on GitHub."
                )
                dao.insertOrUpdateIntegration(notFoundAccount)
                recalibrateAudit(uid)

                dao.insertAnalyticsEvent(
                    AnalyticsEvent(
                        userId = uid,
                        eventName = "GitHub Verification Failed",
                        detail = "User '$trimmed' does not exist on GitHub (HTTP 404)"
                    )
                )
            }
            is GitHubValidationResult.RateLimited -> {
                val rateLimitedAccount = IntegrationAccount(
                    provider = "github",
                    userId = uid,
                    username = trimmed,
                    connectionStatus = "RATE_LIMITED",
                    isConnected = false,
                    errorMessage = apiResult.message,
                    details = "GitHub API rate limit exceeded."
                )
                dao.insertOrUpdateIntegration(rateLimitedAccount)
            }
            is GitHubValidationResult.Error -> {
                val errorAccount = IntegrationAccount(
                    provider = "github",
                    userId = uid,
                    username = trimmed,
                    connectionStatus = "ERROR",
                    isConnected = false,
                    errorMessage = apiResult.message,
                    details = "Error verifying account: ${apiResult.message}"
                )
                dao.insertOrUpdateIntegration(errorAccount)
            }
        }

        return@withContext apiResult
    }

    suspend fun disconnectGitHub() = withContext(Dispatchers.IO) {
        val uid = currentUid()
        val disconnected = IntegrationAccount(
            provider = "github",
            userId = uid,
            username = "",
            connectionStatus = "NOT_CONNECTED",
            isConnected = false,
            lastSyncedAt = 0L,
            avatarUrl = "",
            displayName = "",
            publicReposCount = 0,
            followersCount = 0,
            followingCount = 0,
            publicGistsCount = 0,
            bio = "",
            company = "",
            location = "",
            topRepositoriesJson = "",
            details = "Disconnected. Connect your GitHub profile to sync public repositories.",
            errorMessage = ""
        )
        dao.insertOrUpdateIntegration(disconnected)
        recalibrateAudit(uid)

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "GitHub Disconnected",
                detail = "Disconnected GitHub integration and cleared telemetry."
            )
        )
    }

    suspend fun importGitHubRepoToPortfolio(repo: GitHubRepoItem) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        val newProject = PortfolioProject(
            userId = uid,
            title = repo.name,
            description = repo.description.ifBlank { "Production repository synced from GitHub (${repo.language})." },
            repositoryUrl = repo.url,
            liveUrl = "",
            status = "in_progress",
            technologies = repo.language.ifBlank { "Kotlin, Software Engineering" },
            skillsTargeted = repo.language
        )
        dao.insertProject(newProject)
        recalibrateAudit(uid)

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "GitHub Repo Imported",
                detail = "Imported '${repo.name}' (${repo.language}, ${repo.stars} stars) into portfolio projects."
            )
        )
    }

    private fun buildTopReposJson(repos: List<GitHubRepoItem>): String {
        val jsonArray = org.json.JSONArray()
        repos.forEach { repo ->
            val obj = org.json.JSONObject()
            obj.put("name", repo.name)
            obj.put("description", repo.description)
            obj.put("url", repo.url)
            obj.put("stars", repo.stars)
            obj.put("forks", repo.forks)
            obj.put("language", repo.language)
            obj.put("updatedAt", repo.updatedAt)
            jsonArray.put(obj)
        }
        return jsonArray.toString()
    }

    // Integration Sync
    suspend fun toggleIntegration(provider: String, username: String) = withContext(Dispatchers.IO) {
        val uid = currentUid()
        if (provider == "github") {
            val current = dao.getIntegration("github", uid)
            if (current?.isConnected == true) {
                disconnectGitHub()
            } else {
                validateAndConnectGitHub(username)
            }
        } else {
            val existing = dao.getIntegration(provider, uid)
            val isNowConnected = !(existing?.isConnected ?: false)
            val updated = IntegrationAccount(
                provider = provider,
                userId = uid,
                username = username.ifBlank { "linkedin-user" },
                connectionStatus = if (isNowConnected) "CONNECTED" else "NOT_CONNECTED",
                isConnected = isNowConnected,
                lastSyncedAt = if (isNowConnected) System.currentTimeMillis() else 0L,
                details = if (isNowConnected) "Profile linked • Keyword visibility synced" else "Disconnected"
            )
            dao.insertOrUpdateIntegration(updated)
            recalibrateAudit(uid)
        }
    }

    // === FEATURE 1: JOB DESCRIPTION MATCHER ===
    suspend fun recalculateJobMatch(
        jobPostingId: String,
        expectedOwner: String? = currentProfileOwner()
    ): JobMatchResult = withContext(Dispatchers.IO) {
        val uid = requireNotNull(expectedOwner) { "Sign in to match a job." }
        require(uid == currentProfileOwner()) { "The workspace changed." }
        val job = requireNotNull(dao.visibleJobPostings(uid).first().find { it.id == jobPostingId }) {
            "This job is unavailable in the active workspace."
        }
        val profile = dao.getUserProfile(uid)
        val skills = dao.getUserSkills(uid)
        val projects = dao.getProjects(uid)
        val latestResume = dao.getLatestResumeAudit(uid)

        val match = JobMatcherEngine.evaluateJobMatch(
            jobPosting = job,
            userProfile = profile,
            skills = skills,
            projects = projects,
            latestResume = latestResume
        ).copy(userId = uid)
        dao.insertJobMatchResult(match)
        return@withContext match
    }

    suspend fun analyzeCustomJobDescription(
        company: String,
        title: String,
        level: String,
        minExp: Float,
        jdText: String,
        expectedOwner: String? = currentProfileOwner()
    ): JobMatchResult = withContext(Dispatchers.IO) {
        val uid = requireNotNull(expectedOwner) { "Sign in to match a job." }
        require(uid == currentProfileOwner()) { "The workspace changed." }
        val extractedKeywords = JobMatcherEngine.extractSkills(jdText)
        require(extractedKeywords.isNotEmpty()) {
            "No supported skills found. Paste the role’s technical requirements."
        }
        val customPosting = TargetJobPosting(
            id = "custom_${UUID.randomUUID()}",
            company = company.ifBlank { "Custom Target Company" },
            title = title.ifBlank { "Software Engineer" },
            level = level.ifBlank { "Mid-Senior" },
            location = "Custom / Remote",
            minYearsExperience = minExp,
            requiredKeywords = extractedKeywords.take(6),
            preferredKeywords = extractedKeywords.drop(6),
            fullJobDescription = jdText,
            isPreset = false
        )

        val profile = dao.getUserProfile(uid)
        val skills = dao.getUserSkills(uid)
        val projects = dao.getProjects(uid)
        val latestResume = dao.getLatestResumeAudit(uid)

        val match = JobMatcherEngine.evaluateJobMatch(
            jobPosting = customPosting,
            userProfile = profile,
            skills = skills,
            projects = projects,
            latestResume = latestResume
        ).copy(userId = uid)
        require(uid == currentProfileOwner()) { "The workspace changed." }
        dao.saveCustomMatch(customPosting, match)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Custom JD Matched",
                detail = "Matched against ${customPosting.company} (${customPosting.title}): Score ${match.matchScore}%"
            )
        )
        return@withContext match
    }

    // === FEATURE 2: AI RESUME BULLET REWRITER ===
    fun analyzeBullet(bulletText: String, targetRole: String = "Full Stack Engineer"): BulletAnalysis {
        return ResumeBulletRewriter.analyzeAndRewriteBullet(bulletText, targetRole)
    }

    suspend fun analyzeBulletWithAi(bulletText: String, targetRole: String = "Full Stack Engineer"): BulletAnalysis {
        return ResumeBulletRewriter.analyzeAndRewriteWithAi(bulletText, targetRole)
    }

    suspend fun applyBulletReplacement(
        originalBullet: String,
        newBulletText: String,
        expectedOwner: String,
        sourceAuditId: Long
    ): ResumeAudit = withContext(Dispatchers.IO) {
        require(expectedOwner == currentAuditOwner()) { "The resume workspace changed." }
        val latest = requireNotNull(dao.getLatestResumeAudit(expectedOwner)) { "Analyze a resume first." }
        require(latest.id == sourceAuditId) { "The resume changed. Analyze this line again." }
        val updated = ResumeBulletEdit.replace(latest.rawText, originalBullet, newBulletText)
        analyzeResumeText(updated, latest.filename, expectedOwner, sourceAuditId)
    }

    // === FEATURE 3: CONVERSATIONAL MOCK AI PROBING ===
    suspend fun processInterviewProbingTurn(
        session: InterviewSession,
        questionNumber: Int,
        question: String,
        userAnswer: String,
        isFollowUp: Boolean
    ): Pair<ConversationMessage, Int> = withContext(Dispatchers.IO) {
        val uid = currentCareerStorageOwner()
        require(canStartConversationalInterview() && session.userId == uid) {
            "The interview workspace changed before the answer could be saved."
        }
        require(questionNumber > 0)
        val previous = dao.getInterviewAnswerForQuestion(session.id, uid, questionNumber)
        if (previous != null) return@withContext savedConversationReply(previous)
        check(dao.getInterviewSession(session.id, uid)?.status != "completed") {
            "This interview is complete and cannot accept another answer."
        }

        val (aiMessage, score) = ConversationalInterviewEngine.evaluateAnswerAndGenerateResponseWithAi(
            currentQuestion = question,
            userAnswer = userAnswer,
            isFollowUp = isFollowUp
        )
        require(canStartConversationalInterview() && currentCareerStorageOwner() == uid) {
            "The interview workspace changed before the answer could be saved."
        }
        val answer = InterviewAnswer(
            userId = uid,
            interviewId = session.id,
            questionNumber = questionNumber,
            questionText = question,
            category = "Conversational Probing",
            difficulty = session.difficulty,
            rubric = "Production trade-offs & edge cases",
            answerText = userAnswer,
            score = score,
            clarityScore = 0,
            technicalScore = 0,
            feedback = aiMessage.feedbackSnippet ?: "Completed round.",
            suggestedImprovement = "Review the question-specific evaluation criteria and validate your answer with a qualified reviewer; this practice estimate is not a verified skill assessment.",
            conversationReply = aiMessage.content,
            conversationReplyIsQuestion = aiMessage.isProbingQuestion
        )
        // Room commits the exact reply, answer, session and required audit changes together.
        val (saved, _) = dao.saveInterviewAnswerOnce(answer, session, isFollowUp) {
            recalibrateAudit(uid)
        }
        savedConversationReply(saved)
    }

    private fun savedConversationReply(answer: InterviewAnswer): Pair<ConversationMessage, Int> {
        // Older rows have no stored generated reply. Recover a local practice prompt only;
        // never resend an existing answer or claim we recovered the original AI output.
        val wasFollowUp = answer.questionNumber > 1
        val reply = answer.conversationReply ?: (
            "The original reply wasn't stored. Here's an offline practice reply.\n\n" +
                ConversationalInterviewEngine.evaluateAnswerAndGenerateResponse(
                    currentQuestion = answer.questionText,
                    userAnswer = answer.answerText,
                    isFollowUp = wasFollowUp
                ).first.content
            )
        return ConversationMessage(
            id = "saved_turn_${answer.id}",
            sender = "AI",
            content = reply,
            timestamp = answer.submittedAt,
            isProbingQuestion = answer.conversationReplyIsQuestion ?: !wasFollowUp,
            feedbackSnippet = answer.feedback
        ) to answer.score
    }

    // === FEATURE 4: 1-CLICK CAREER STARTER PRESETS (COLD-START RESOLUTION) ===
    suspend fun applyCareerStarterTemplate(roleName: String, expectedOwner: String? = userIdProvider()) = withContext(Dispatchers.IO) {
        val uid = requireNotNull(expectedOwner) { "Sign in to apply a career preset." }
        require(uid == userIdProvider()) { "The career workspace changed before applying the preset." }
        val normalizedRole = roleName.trim()
        require(normalizedRole.isNotBlank()) { "Choose a target role before applying a career preset." }

        val currentProfile = dao.getUserProfile(uid) ?: UserProfile(id = uid)
        dao.insertOrUpdateProfile(applyCareerStarterRole(currentProfile, uid, normalizedRole))

        // Recalculate derived guidance from the user's real evidence only.
        // Never clear or fabricate user skills, projects, salary, headline, or readiness.
        recalibrateSkillGaps(normalizedRole, uid)
        generateRoadmapForRole(normalizedRole, uid)
        recalibrateAudit(uid)

        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Career Target Role Updated",
                detail = "Updated target role to $normalizedRole; existing skills and projects were preserved."
            )
        )
    }

    // === JOB APPLICATION CRM ACTIONS ===
    suspend fun addJobApplication(app: JobApplication): Boolean = withContext(Dispatchers.IO) {
        val uid = currentCareerStorageOwner()
        // A UI draft carries the owner captured before any asynchronous work. Never rebind it.
        require(app.userId == "legacy_user" || app.userId == uid) {
            "This application draft belongs to a different workspace."
        }
        dao.saveJobApplicationOnce(
            app.copy(userId = uid),
            AnalyticsEvent(
                userId = uid,
                eventName = "Job Application Added",
                detail = "Added ${app.company} (${app.roleTitle}) to pipeline [${app.stage}]"
            )
        )
    }

    suspend fun updateJobApplicationStage(app: JobApplication, newStage: String): Boolean = withContext(Dispatchers.IO) {
        val uid = currentAuditOwner()
        if (uid == null || app.userId != uid) return@withContext false
        if (dao.updateOwnedJobApplicationStage(app.id, uid, newStage) == 0) return@withContext false
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Application Stage Advanced",
                detail = "${app.company} -> $newStage"
            )
        )
        true
    }

    suspend fun deleteJobApplication(app: JobApplication): Boolean = withContext(Dispatchers.IO) {
        val uid = currentAuditOwner()
        uid != null && app.userId == uid && dao.deleteOwnedJobApplication(app.id, uid) > 0
    }

    // === CODING SANDBOX ACTIONS ===
    suspend fun toggleCodingChallengeCompletion(challengeId: String) = withContext(Dispatchers.IO) {
        val challenge = dao.getCodingChallenge(challengeId, currentUid())
        if (challenge != null) {
            val updated = challenge.copy(isCompleted = !challenge.isCompleted)
            dao.updateCodingChallenge(updated)
            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = currentUid(),
                    eventName = if (updated.isCompleted) "Challenge Completed" else "Challenge Reopened",
                    detail = "Self-reported coding practice state for ${challenge.title}; static checks do not execute or externally grade code."
                )
            )
        }
    }

    // === SKILL SPRINTS ACTIONS ===
    suspend fun toggleSprintMilestone(sprintId: String, milestoneIndex: Int) = withContext(Dispatchers.IO) {
        val sprint = dao.getSkillSprint(sprintId, currentUid())
        if (sprint != null && !sprint.isClaimed) {
            val total = sprint.milestoneTasks.size
            val newCompleted = nextSprintCompletedMilestones(sprint.completedMilestones, total, milestoneIndex)
                ?: return@withContext
            val updated = sprint.copy(
                completedMilestones = newCompleted,
                currentDay = min(sprint.durationDays, max(1, newCompleted * 2))
            )
            dao.updateSkillSprint(updated)
            dao.insertAnalyticsEvent(
                AnalyticsEvent(
                    userId = currentUid(),
                    eventName = "Sprint Milestone Updated",
                    detail = "${sprint.sprintTitle}: $newCompleted/$total completed"
                )
            )
        }
    }

    suspend fun generateSkillSprintFromGap(gapId: Long): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUid()
        if (uid.isBlank() || uid == "legacy_user") return@withContext false
        val activeRole = dao.getUserProfile(uid)?.targetRole.orEmpty()
        val gap = dao.getSkillGaps(uid).firstOrNull { it.id == gapId } ?: return@withContext false
        if (!isSkillGapForActiveRole(gap, activeRole)) return@withContext false
        val sprint = buildSkillSprintFromGap(uid, gap)
        if (dao.getSkillSprint(sprint.id, uid) != null) return@withContext false
        dao.insertSkillSprint(sprint)
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = uid,
                eventName = "Skill Sprint Generated",
                detail = "Practice sprint generated from saved ${gap.skillName} gap for ${gap.targetRole}."
            )
        )
        true
    }

    suspend fun claimSprintReward(sprintId: String): Boolean = withContext(Dispatchers.IO) {
        val sprint = dao.getSkillSprint(sprintId, currentUid()) ?: return@withContext false
        if (!isSprintReadyToClaim(sprint)) return@withContext false
        dao.updateSkillSprint(sprint.copy(isClaimed = true))
        dao.insertAnalyticsEvent(
            AnalyticsEvent(
                userId = currentUid(),
                eventName = "Sprint Completion Self-Reported",
                detail = "Self-reported completion of ${sprint.sprintTitle}; no external proof was verified."
            )
        )
        true
    }
    // Save and edit using the same captured owner and canonical database ID.
    private suspend fun mutateOpportunity(
        opportunityId: String,
        expectedOwner: String?,
        event: ((CareerOpportunity) -> AnalyticsEvent)? = null,
        update: suspend (String) -> Int
    ): CareerOpportunity? = withContext(Dispatchers.IO) {
        val owner = expectedOwner ?: return@withContext null
        if (currentProfileOwner() != owner) return@withContext null
        if (update(owner) == 0) return@withContext null
        val stored = dao.getOpportunityById(opportunityId, owner) ?: return@withContext null
        event?.invoke(stored)?.let { dao.insertAnalyticsEvent(it) }
        stored
    }

    suspend fun updateOpportunityStatus(
        opportunityId: String, newStatus: String, expectedOwner: String? = currentProfileOwner()
    ): CareerOpportunity? = mutateOpportunity(opportunityId, expectedOwner, event = {
        AnalyticsEvent(userId = it.userId, eventName = "Opportunity Status Changed", detail = "${it.title} -> $newStatus")
    }) { owner ->
        dao.updateOpportunityStatus(opportunityId, owner, newStatus)
    }

    suspend fun updateOpportunityNotes(
        opportunityId: String, notes: String, expectedOwner: String? = currentProfileOwner()
    ): CareerOpportunity? = mutateOpportunity(opportunityId, expectedOwner) { owner ->
        dao.updateOpportunityNotes(opportunityId, owner, notes)
    }

    suspend fun toggleOpportunityReminder(
        opportunityId: String, reminderSet: Boolean, expectedOwner: String? = currentProfileOwner()
    ): CareerOpportunity? = mutateOpportunity(opportunityId, expectedOwner, event = {
        AnalyticsEvent(userId = it.userId, eventName = if (reminderSet) "Deadline Flag Set" else "Deadline Flag Cleared", detail = it.title)
    }) { owner ->
        dao.updateOpportunityReminder(opportunityId, owner, reminderSet)
    }

    suspend fun addCustomOpportunity(
        opportunity: CareerOpportunity, expectedOwner: String? = currentProfileOwner()
    ): CareerOpportunity? = withContext(Dispatchers.IO) {
        val owner = expectedOwner ?: return@withContext null
        if (currentProfileOwner() != owner) return@withContext null
        if (opportunity.userId != "legacy_user" && opportunity.userId != owner) return@withContext null
        val stored = opportunity.copy(
            id = opportunityIdForUser(owner, opportunity.id),
            userId = owner,
            matchScore = 0
        )
        dao.saveCustomOpportunity(stored,
            AnalyticsEvent(
                userId = owner,
                eventName = "Custom Opportunity Added",
                detail = stored.title
            )
        )
        stored
    }
}

internal fun createSelfReportedSkill(skillName: String, category: String, level: Int): UserSkill {
    require(skillName.isNotBlank() && category.isNotBlank())
    require(level in 1..5)
    return UserSkill(
        skillName = skillName.trim(),
        category = category.trim(),
        proficiencyLevel = level,
        verified = false,
        source = "self_reported"
    )
}

internal fun applyCareerStarterRole(profile: UserProfile, userId: String, roleName: String): UserProfile {
    require(roleName.isNotBlank()) { "Target role cannot be blank." }
    return profile.copy(id = userId, targetRole = roleName.trim())
}

internal fun shouldSeedInitialCodingChallenges(
    seedChallengeId: String?,
    existingSeedChallenge: CodingChallenge?
): Boolean = seedChallengeId != null && existingSeedChallenge == null

