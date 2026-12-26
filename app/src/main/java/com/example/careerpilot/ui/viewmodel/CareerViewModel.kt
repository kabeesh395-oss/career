package com.example.careerpilot.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.careerpilot.data.firebase.AuthUserState
import com.example.careerpilot.data.firebase.CloudSyncStatus
import com.example.careerpilot.data.firebase.CloudSyncOwner
import com.example.careerpilot.data.firebase.FirebaseAuthManager
import com.example.careerpilot.data.firebase.FirestoreSyncManager
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.data.model.*
import com.example.careerpilot.data.remote.gemini.GeminiClient
import com.example.careerpilot.data.remote.gemini.GeminiConnectivityResult
import com.example.careerpilot.data.remote.gemini.SearchGroundedResult
import com.example.careerpilot.data.remote.gemini.SearchGroundingService
import com.example.careerpilot.data.remote.github.GitHubRepoItem
import com.example.careerpilot.data.remote.github.GitHubValidationResult
import com.example.careerpilot.data.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class UploadedPdfInfo(
    val fileName: String,
    val fileSizeFormatted: String,
    val pageCount: Int,
    val charCount: Int,
    val rawText: String,
    val timestamp: Long = System.currentTimeMillis(),
    val parsedData: ParsedResumeData? = null,
    val isAiEnhanced: Boolean = false
)

sealed interface ResumeUploadState {
    object Idle : ResumeUploadState
    data class DragHover(val isDraggingOver: Boolean = true) : ResumeUploadState
    data class Processing(
        val fileName: String,
        val step: String,
        val progress: Float, // 0.0f to 1.0f
        val details: String = ""
    ) : ResumeUploadState
    data class Success(
        val info: UploadedPdfInfo,
        val message: String
    ) : ResumeUploadState
    data class Error(
        val errorMessage: String,
        val reasonCode: String? = null,
        val canRetry: Boolean = true
    ) : ResumeUploadState
}

private const val DEVICE_LOCAL_CAREER_OWNER = "careerhub_device_local_v1"

class CareerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: CareerRepository
    val userPreferencesManager: com.example.careerpilot.data.local.UserPreferencesManager = com.example.careerpilot.data.local.UserPreferencesManager(application)
    val authManager: FirebaseAuthManager = FirebaseAuthManager(application)
    val syncManager: FirestoreSyncManager = FirestoreSyncManager(
        authManager = authManager,
        dao = AppDatabase.getDatabase(application).careerDao(),
        context = application
    )

    val authUserState: StateFlow<AuthUserState> = authManager.userState
    fun isFirebaseConfigured(): Boolean = authManager.isFirebaseConfigured()

    private val offlineCareerOwner = DEVICE_LOCAL_CAREER_OWNER.takeUnless { isFirebaseConfigured() }
    private val applicationDraftController = ApplicationDraftController(::currentApplicationDraftOwner)
    internal val applicationDraft = applicationDraftController.draft
    internal val applicationDraftOwner = authUserState
        .map { state -> state.uid?.takeIf { state.isAuthenticated && it.isNotBlank() } ?: offlineCareerOwner }
        .stateIn(viewModelScope, SharingStarted.Eagerly, offlineCareerOwner)
    private val customGeminiApiKeyValue: StateFlow<String> = userPreferencesManager.customGeminiApiKey.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ""
    )
    val hasCustomGeminiApiKey: StateFlow<Boolean> = customGeminiApiKeyValue
        .map { it.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _geminiConnectivityResult = MutableStateFlow<GeminiConnectivityResult?>(null)
    val geminiConnectivityResult: StateFlow<GeminiConnectivityResult?> = _geminiConnectivityResult.asStateFlow()
    private val _isCheckingGeminiConnectivity = MutableStateFlow(false)
    val isCheckingGeminiConnectivity: StateFlow<Boolean> = _isCheckingGeminiConnectivity.asStateFlow()
    
    private val _cloudSyncStatus = MutableStateFlow(CloudSyncStatus())
    val cloudSyncStatus: StateFlow<CloudSyncStatus> = _cloudSyncStatus.asStateFlow()

    private val _searchGroundedResult = MutableStateFlow<SearchGroundedResult?>(null)
    val searchGroundedResult: StateFlow<SearchGroundedResult?> = _searchGroundedResult.asStateFlow()

    private val _isSearchingGrounding = MutableStateFlow(false)
    val isSearchingGrounding: StateFlow<Boolean> = _isSearchingGrounding.asStateFlow()

    private val _uploadedPdfInfo = MutableStateFlow<UploadedPdfInfo?>(null)
    val uploadedPdfInfo: StateFlow<UploadedPdfInfo?> = _uploadedPdfInfo.asStateFlow()

    private val _resumeUploadState = MutableStateFlow<ResumeUploadState>(ResumeUploadState.Idle)
    val resumeUploadState: StateFlow<ResumeUploadState> = _resumeUploadState.asStateFlow()

    private var lastUploadedUri: android.net.Uri? = null

    val userProfile: StateFlow<UserProfile?>
    val userSkills: StateFlow<List<UserSkill>>
    val skillGaps: StateFlow<List<SkillGap>>
    val activeRoadmap: StateFlow<Roadmap?>
    val roadmapItems: StateFlow<List<RoadmapItem>>
    val projects: StateFlow<List<PortfolioProject>>
    val latestResumeAudit: StateFlow<ResumeAudit?>
    val resumeAudits: StateFlow<List<ResumeAudit>>
    val interviews: StateFlow<List<InterviewSession>>
    val learningResources: StateFlow<List<LearningResource>>
    val integrations: StateFlow<List<IntegrationAccount>>
    val recentAnalytics: StateFlow<List<AnalyticsEvent>>
    val auditIssues: StateFlow<List<AuditIssue>>
    val auditOwner: StateFlow<String?>
    val jobPostings: StateFlow<List<TargetJobPosting>>
    val jobMatches: StateFlow<List<JobMatchResult>>
    val jobApplications: StateFlow<List<JobApplication>>
    val codingChallenges: StateFlow<List<CodingChallenge>>
    val peerMatches: StateFlow<List<PeerMatch>>
    val skillSprints: StateFlow<List<SkillSprint>>
    val opportunities: StateFlow<List<CareerOpportunity>>

    private val _selectedOpportunityCategory = MutableStateFlow("ALL")
    val selectedOpportunityCategory: StateFlow<String> = _selectedOpportunityCategory.asStateFlow()

    private val _opportunitySearchQuery = MutableStateFlow("")
    val opportunitySearchQuery: StateFlow<String> = _opportunitySearchQuery.asStateFlow()

    private val _selectedOpportunity = MutableStateFlow<CareerOpportunity?>(null)
    val selectedOpportunity: StateFlow<CareerOpportunity?> = _selectedOpportunity.asStateFlow()

    private var matchRequest = 0L
    private val _matchingJob = MutableStateFlow(false)
    val matchingJob = _matchingJob.asStateFlow()
    private val _selectedJobPosting = MutableStateFlow<TargetJobPosting?>(null)
    val selectedJobPosting: StateFlow<TargetJobPosting?> = _selectedJobPosting.asStateFlow()

    private val _activeJobMatch = MutableStateFlow<JobMatchResult?>(null)
    val activeJobMatch: StateFlow<JobMatchResult?> = _activeJobMatch.asStateFlow()

    private var bulletRequest = 0L
    private var bulletOwner: String? = null
    internal var bulletSourceId: Long? = null
        private set
    private var bulletJob: kotlinx.coroutines.Job? = null
    private val _bulletBusy = MutableStateFlow(false)
    val bulletBusy = _bulletBusy.asStateFlow()
    private val _bulletAnalysis = MutableStateFlow<BulletAnalysis?>(null)
    val bulletAnalysis: StateFlow<BulletAnalysis?> = _bulletAnalysis.asStateFlow()

    private val _conversationalMessages = MutableStateFlow<List<ConversationMessage>>(emptyList())
    val conversationalMessages: StateFlow<List<ConversationMessage>> = _conversationalMessages.asStateFlow()

    private val _interviewDraftText = MutableStateFlow("")
    val interviewDraftText: StateFlow<String> = _interviewDraftText.asStateFlow()

    private val _isConversationalMode = MutableStateFlow(true)
    val isConversationalMode: StateFlow<Boolean> = _isConversationalMode.asStateFlow()

    private val _currentProbeChallenge = MutableStateFlow<ProbingChallenge?>(null)
    val currentProbeChallenge: StateFlow<ProbingChallenge?> = _currentProbeChallenge.asStateFlow()

    private val _workspaceAuditSummary = MutableStateFlow<WorkspaceAuditSummary?>(null)
    internal val workspaceAuditSummary = _workspaceAuditSummary.asStateFlow()
    val auditSummary: StateFlow<AuditScoreSummary>

    internal fun auditOwnerFor(state: AuthUserState): String? =
        state.uid?.takeIf { state.isAuthenticated && it.isNotBlank() } ?: offlineCareerOwner

    private fun publishAuditSummary(owner: String, summary: AuditScoreSummary) {
        if (repository.currentAuditOwner() == owner) {
            _workspaceAuditSummary.value = WorkspaceAuditSummary(owner, summary)
        }
    }

    private val _nextBestAction = MutableStateFlow<NextBestAction?>(null)
    val nextBestAction: StateFlow<NextBestAction?> = _nextBestAction.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _activeInterviewSession = MutableStateFlow<InterviewSession?>(null)
    val activeInterviewSession: StateFlow<InterviewSession?> = _activeInterviewSession.asStateFlow()

    private val _currentInterviewQuestionIndex = MutableStateFlow(0)
    val currentInterviewQuestionIndex: StateFlow<Int> = _currentInterviewQuestionIndex.asStateFlow()

    private val _interviewAnswers = MutableStateFlow<List<InterviewAnswer>>(emptyList())
    val interviewAnswers: StateFlow<List<InterviewAnswer>> = _interviewAnswers.asStateFlow()

    private val _lastEvaluation = MutableStateFlow<InterviewAnswer?>(null)
    val lastEvaluation: StateFlow<InterviewAnswer?> = _lastEvaluation.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _salaryNegotiation = MutableStateFlow(SalaryNegotiationState())
    val salaryNegotiation: StateFlow<SalaryNegotiationState> = _salaryNegotiation.asStateFlow()

    fun updateSalaryNegotiation(
        baseSalary: Double,
        equityGrant: Double,
        signOn: Double,
        bonusPercent: Double,
        scenarioIndex: Int
    ) {
        val owner = repository.currentProfileOwner() ?: return
        _salaryNegotiation.value = SalaryNegotiationState(
            baseSalary = baseSalary,
            equityGrant = equityGrant,
            signOn = signOn,
            bonusPercent = bonusPercent,
            selectedScenarioIndex = scenarioIndex
        )
        viewModelScope.launch {
            try {
                val current = userProfile.value?.takeIf { it.id == owner } ?: return@launch
                val encoded = "${baseSalary.toLong()};${equityGrant.toLong()};${signOn.toLong()};${bonusPercent.toLong()};$scenarioIndex"
                repository.updateProfile(current.copy(targetSalary = encoded))
            } catch (e: Exception) {
                Log.w("CareerViewModel", "Could not persist salary model: ${e.message}")
            }
        }
    }

    init {
        val db = AppDatabase.getDatabase(application)
        val currentUserIdFlow = authManager.userState.map { state ->
            if (state.isAuthenticated && !state.uid.isNullOrBlank()) state.uid else null
        }

        repository = CareerRepository(
            dao = db.careerDao(),
            userIdFlow = currentUserIdFlow,
            userIdProvider = { authManager.getCurrentUserId() },
            offlineCareerOwner = offlineCareerOwner
        )

        viewModelScope.launch {
            applicationDraftOwner.collect { applicationDraftController.onOwnerChanged() }
        }

        viewModelScope.launch {
            currentUserIdFlow.distinctUntilChanged().collect {
                _matchingJob.value = false
                ++matchRequest
                _selectedJobPosting.value = null
                _activeJobMatch.value = null
                _selectedOpportunity.value = null
                clearBulletAnalysis()
                _nextBestAction.value = null
                clearUploadedPdf()
                val active = _activeInterviewSession.value
                if (active != null && active.userId != repository.currentCareerStorageOwner()) {
                    exitActiveInterview()
                }
            }
        }

        userProfile = repository.userProfileFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), null
        )
        userSkills = repository.userSkillsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        skillGaps = repository.skillGapsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        activeRoadmap = repository.activeRoadmapFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), null
        )
        roadmapItems = repository.roadmapItemsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        projects = repository.projectsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        latestResumeAudit = repository.latestResumeAuditFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), null
        )
        resumeAudits = repository.resumeAuditsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        interviews = repository.interviewsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        learningResources = repository.learningResourcesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        integrations = repository.integrationsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        recentAnalytics = repository.recentAnalyticsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        auditOwner = repository.auditOwnerFlow.stateIn(
            viewModelScope, SharingStarted.Eagerly, repository.currentAuditOwner()
        )
        auditSummary = combine(auditOwner, workspaceAuditSummary, ::visibleAuditSummary)
            .stateIn(viewModelScope, SharingStarted.Eagerly, AuditScoreSummary())
        auditIssues = repository.auditIssuesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        jobPostings = repository.jobPostingsFlow.stateIn(
            viewModelScope, SharingStarted.Eagerly, emptyList()
        )
        jobMatches = repository.jobMatchesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        jobApplications = repository.jobApplicationsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        codingChallenges = repository.codingChallengesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        peerMatches = repository.peerMatchesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        skillSprints = repository.skillSprintsFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )
        opportunities = repository.opportunitiesFlow.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

        viewModelScope.launch {
            combine(applicationDraftOwner, userProfile) { owner, profile ->
                profile?.takeIf { owner != null && it.id == owner }?.targetSalary
            }.distinctUntilChanged().collect { saved ->
                val parts = saved.orEmpty().split(";")
                fun amount(i: Int) = parts[i].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                _salaryNegotiation.value = if (parts.size == 5) SalaryNegotiationState(
                    baseSalary = amount(0), equityGrant = amount(1), signOn = amount(2), bonusPercent = amount(3),
                    selectedScenarioIndex = parts[4].toIntOrNull()?.takeIf { it in SalaryNegotiationEngine.SCENARIOS.indices } ?: 0
                ) else SalaryNegotiationState()
            }
        }

        viewModelScope.launch {
            authUserState.collectLatest { authState ->
                val uid = if (authState.isAuthenticated && !authState.uid.isNullOrBlank()) authState.uid else null
                repository.initializeDefaultDataIfEmpty(uid)
                if (uid != null) {
                    val summary = repository.recalibrateAudit(uid)
                    publishAuditSummary(uid, summary)
                    val preset = repository.jobPostingsFlow.first().firstOrNull { it.isPreset }
                    if (preset != null && _selectedJobPosting.value == null && _activeJobMatch.value == null && !_matchingJob.value) {
                        selectJobPosting(preset)
                    }
                    refreshNextBestAction()
                } else {
                    _workspaceAuditSummary.value = null
                    _activeJobMatch.value = null
                    _nextBestAction.value = null
                }
            }
        }

        viewModelScope.launch {
            auditIssues.collect { issues ->
                val owner = repository.currentAuditOwner() ?: return@collect
                if (issues.any { it.userId != owner }) return@collect
                val profile = visibleAuditProfile(owner, userProfile.value)
                val hasEvaluatedData = profile?.readinessScore != null && profile.readinessScore > 0
                if (!hasEvaluatedData) {
                    val current = visibleAuditSummary(owner, _workspaceAuditSummary.value)
                    publishAuditSummary(owner, current.copy(
                        readinessScore = null,
                        netAuditScore = null,
                        totalDemerits = 0,
                        criticalCount = 0,
                        highCount = 0,
                        mediumCount = 0,
                        lowCount = 0,
                        resolvedCount = 0,
                        totalIssuesCount = 0,
                        hasEvaluatedData = false,
                        profileConfidence = "NOT_EVALUATED",
                        lastEvaluatedAt = System.currentTimeMillis()
                    ))
                } else {
                    val baseReadiness = profile.readinessScore
                    val openIssues = issues.filter { it.status != "RESOLVED" }
                    val totalDemerits = openIssues.sumOf { it.scoreImpact }
                    val netScore = kotlin.math.max(0, kotlin.math.min(100, baseReadiness + totalDemerits))
                    val critical = openIssues.count { it.severity == "CRITICAL" }
                    val high = openIssues.count { it.severity == "HIGH" }
                    val medium = openIssues.count { it.severity == "MEDIUM" }
                    val low = openIssues.count { it.severity == "LOW" }
                    val resolved = issues.count { it.status == "RESOLVED" }

                    val current = visibleAuditSummary(owner, _workspaceAuditSummary.value)
                    publishAuditSummary(owner, current.copy(
                        readinessScore = baseReadiness,
                        netAuditScore = netScore,
                        totalDemerits = totalDemerits,
                        criticalCount = critical,
                        highCount = high,
                        mediumCount = medium,
                        lowCount = low,
                        resolvedCount = resolved,
                        totalIssuesCount = issues.size,
                        hasEvaluatedData = true,
                        lastEvaluatedAt = System.currentTimeMillis()
                    ))
                }
            }
        }

    }

    fun clearMessage() {
        _userMessage.value = null
    }

    fun recalibrateAudit() {
        val owner = repository.currentAuditOwner() ?: return
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val summary = repository.recalibrateAudit(owner)
                if (repository.currentAuditOwner() != owner) return@launch
                publishAuditSummary(owner, summary)
                refreshNextBestAction()
                _userMessage.value = "Red flag audit refreshed. Net readiness: ${summary.netAuditScore}%."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (repository.currentAuditOwner() == owner) {
                    _userMessage.value = "Recalibration failed: ${e.message}"
                }
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun updateAuditIssueStatus(issueId: String, newStatus: String, owner: String) {
        viewModelScope.launch {
            if (repository.updateAuditIssueStatus(issueId, newStatus, owner) &&
                repository.currentAuditOwner() == owner
            ) {
                refreshNextBestAction()
                _userMessage.value = "Issue status updated to $newStatus."
            }
        }
    }

    fun refreshNextBestAction() {
        viewModelScope.launch {
            _nextBestAction.value = repository.getNextBestAction()
        }
    }

    internal fun profileOwnerFor(state: AuthUserState): String? = auditOwnerFor(state)

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    fun updateProfileEntity(profile: UserProfile) {
        viewModelScope.launch {
            try {
                repository.updateProfile(profile)
                refreshNextBestAction()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _userMessage.value = "Profile update did not complete. Reopen the active workspace and retry."
            }
        }
    }

    fun updateProfile(
        fullName: String,
        headline: String,
        bio: String,
        location: String,
        education: String,
        experienceYears: Float,
        targetRole: String,
        targetIndustry: String,
        targetSalary: String,
        targetCompanyTier: String,
        expectedOwner: String? = repository.currentProfileOwner()
    ) {
        if (_isSavingProfile.value) return
        if (expectedOwner == null || expectedOwner != repository.currentProfileOwner()) {
            _userMessage.value = "No active profile workspace. Sign in or reopen the profile before saving."
            return
        }
        _isSavingProfile.value = true
        viewModelScope.launch {
            try {
                val current = repository.profileSnapshotForOwner(expectedOwner)
                val updated = current.copy(
                    fullName = fullName,
                    headline = headline,
                    bio = bio,
                    location = location,
                    education = education,
                    experienceYears = experienceYears,
                    targetRole = targetRole,
                    targetIndustry = targetIndustry,
                    targetSalary = targetSalary,
                    targetCompanyTier = targetCompanyTier
                )
                repository.updateProfile(updated)
                if (repository.currentProfileOwner() == expectedOwner) {
                    refreshNextBestAction()
                    _userMessage.value = "Profile saved."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (repository.currentProfileOwner() == expectedOwner) {
                    _userMessage.value = "Profile update did not complete. Check your details and retry."
                }
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun initializeDefaultDataIfEmpty() {
        viewModelScope.launch {
            val owner = repository.currentAuditOwner()
            repository.initializeDefaultDataIfEmpty()
            if (owner != null && repository.currentAuditOwner() == owner) {
                publishAuditSummary(owner, repository.recalibrateAudit(owner))
            }
            refreshNextBestAction()
        }
    }

    fun applyCareerStarterTemplate(roleName: String) {
        val expectedOwner = authManager.getAuthenticatedUserId()
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                repository.applyCareerStarterTemplate(roleName, expectedOwner)
                refreshNextBestAction()
                _userMessage.value = "Target role updated for $roleName. Existing skills and projects were preserved; your skill gaps and roadmap were recalculated."
            } catch (e: Exception) {
                _userMessage.value = "Failed to apply preset: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun runCareerAnalysis(targetRole: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                repository.recalibrateSkillGaps(targetRole)
                refreshNextBestAction()
                _userMessage.value = "Career readiness calibrated successfully."
            } catch (e: Exception) {
                _userMessage.value = "Analysis failed: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun addOrUpdateSkill(skillName: String, category: String, level: Int) {
        val expectedOwner = repository.currentProfileOwner()
        viewModelScope.launch {
            try {
                repository.addOrUpdateUserSkill(createSelfReportedSkill(skillName, category, level), expectedOwner)
                if (repository.currentProfileOwner() == expectedOwner) {
                    refreshNextBestAction()
                    _userMessage.value = "Skill '$skillName' updated (Level $level/5)."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _userMessage.value = "Skill update did not complete. Reopen the active workspace and retry."
            }
        }
    }

    fun deleteSkill(skill: UserSkill) {
        viewModelScope.launch {
            try {
                repository.deleteUserSkill(skill)
                if (repository.currentProfileOwner() == skill.userId) {
                    refreshNextBestAction()
                    _userMessage.value = "Skill '${skill.skillName}' removed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _userMessage.value = "Skill removal did not complete."
            }
        }
    }

    fun generateRoadmap(targetRole: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                repository.generateRoadmapForRole(targetRole)
                refreshNextBestAction()
                _userMessage.value = "Generated 3-phase trajectory for $targetRole."
            } catch (e: Exception) {
                _userMessage.value = "Failed to generate roadmap: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun toggleRoadmapTask(taskId: Long) {
        viewModelScope.launch {
            repository.toggleRoadmapItem(taskId)
            refreshNextBestAction()
        }
    }

    fun analyzeResume(text: String, filename: String = "Uploaded_Resume.pdf") {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val audit = repository.analyzeResumeText(text, filename)
                refreshNextBestAction()
                _userMessage.value = "Resume audit completed. Score: ${audit.overallScore}%."
            } catch (e: Exception) {
                _userMessage.value = "Resume analysis failed: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun startInterview(difficulty: String = "Intermediate") {
        viewModelScope.launch {
            val profile = userProfile.value
            val role = profile?.targetRole ?: "Full Stack Engineer"
            val session = repository.startInterviewSession(role, difficulty)
            _activeInterviewSession.value = session
            _currentInterviewQuestionIndex.value = 0
            _interviewAnswers.value = emptyList()
            _lastEvaluation.value = null
        }
    }

    fun submitInterviewAnswer(answerText: String) {
        val session = _activeInterviewSession.value ?: return
        if (_isAnalyzing.value || session.userId != repository.currentCareerStorageOwner()) return
        val qIndex = _currentInterviewQuestionIndex.value
        _isAnalyzing.value = true
        viewModelScope.launch {
            try {
                val answer = repository.submitInterviewAnswer(session.id, qIndex, answerText)
                _lastEvaluation.value = answer
                _interviewAnswers.value = (_interviewAnswers.value + answer).distinctBy { it.questionNumber }

                if (qIndex + 1 < BenchmarkCatalog.INTERVIEW_QUESTIONS.size) {
                    _currentInterviewQuestionIndex.value = qIndex + 1
                } else {
                    _userMessage.value = "Interview completed! Overall score: ${session.overallScore}%."
                }
                refreshNextBestAction()
            } catch (e: Exception) {
                _userMessage.value = "Error evaluating answer: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun exitActiveInterview() {
        _activeInterviewSession.value = null
        _currentInterviewQuestionIndex.value = 0
        _lastEvaluation.value = null
        _conversationalMessages.value = emptyList()
        _interviewDraftText.value = ""
    }

    fun addPortfolioProject(
        title: String,
        description: String,
        repoUrl: String,
        liveUrl: String,
        status: String,
        technologies: String,
        skillsTargeted: String
    ) {
        viewModelScope.launch {
            repository.addProject(
                PortfolioProject(
                    title = title,
                    description = description,
                    repositoryUrl = repoUrl,
                    liveUrl = liveUrl,
                    status = status,
                    technologies = technologies,
                    skillsTargeted = skillsTargeted
                )
            )
            refreshNextBestAction()
            _userMessage.value = "Project '$title' added to portfolio."
        }
    }

    fun deletePortfolioProject(project: PortfolioProject) {
        viewModelScope.launch {
            repository.deleteProject(project)
            refreshNextBestAction()
            _userMessage.value = "Project deleted."
        }
    }

    // REAL LEARNING RESOURCE WORKFLOW
    fun startLearningResource(resourceId: Long) {
        viewModelScope.launch {
            repository.startLearningResource(resourceId)
            refreshNextBestAction()
            _userMessage.value = "Learning session started."
        }
    }

    fun updateLearningProgress(
        resourceId: Long,
        additionalMinutes: Int,
        newProgressPercent: Int,
        userNotes: String = ""
    ) {
        viewModelScope.launch {
            repository.updateLearningProgress(resourceId, additionalMinutes, newProgressPercent, userNotes)
            refreshNextBestAction()
        }
    }

    fun verifyAndCompleteLearning(
        resourceId: Long,
        selectedQuizIndex: Int,
        userNotes: String = "",
        onResult: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val success = repository.verifyAndCompleteLearning(resourceId, selectedQuizIndex, userNotes)
            refreshNextBestAction()
            if (success) {
                _userMessage.value = "Resource comprehension verified! Completed."
            } else {
                _userMessage.value = "Comprehension check incorrect. Please review the material."
            }
            onResult?.invoke(success)
        }
    }

    fun resetLearningResource(resourceId: Long) {
        viewModelScope.launch {
            repository.resetLearningResource(resourceId)
            refreshNextBestAction()
            _userMessage.value = "Learning progress reset."
        }
    }

    fun toggleLearningCompleted(resource: LearningResource) {
        viewModelScope.launch {
            repository.toggleLearningCompleted(resource)
            refreshNextBestAction()
        }
    }

    // REAL GITHUB INTEGRATION & API TELEMETRY
    fun connectGitHub(username: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val result = repository.validateAndConnectGitHub(username)
                refreshNextBestAction()
                when (result) {
                    is GitHubValidationResult.Success -> {
                        _userMessage.value = "Connected to GitHub profile '${result.profile.username}' (${result.profile.publicRepos} public repositories verified)."
                    }
                    is GitHubValidationResult.UserNotFound -> {
                        _userMessage.value = "GitHub user '$username' not found (HTTP 404)."
                    }
                    is GitHubValidationResult.RateLimited -> {
                        _userMessage.value = "GitHub API rate limit reached. Please retry in a few moments."
                    }
                    is GitHubValidationResult.Error -> {
                        _userMessage.value = "Failed to connect to GitHub: ${result.message}"
                    }
                }
            } catch (e: Exception) {
                _userMessage.value = "Error connecting to GitHub: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun disconnectGitHub() {
        viewModelScope.launch {
            repository.disconnectGitHub()
            refreshNextBestAction()
            _userMessage.value = "GitHub account disconnected."
        }
    }

    fun refreshGitHubData() {
        viewModelScope.launch {
            val github = integrations.value.find { it.provider == "github" }
            if (github != null && github.username.isNotBlank()) {
                connectGitHub(github.username)
            } else {
                _userMessage.value = "No GitHub account currently configured to refresh."
            }
        }
    }

    fun importGitHubRepoToPortfolio(repo: GitHubRepoItem) {
        viewModelScope.launch {
            repository.importGitHubRepoToPortfolio(repo)
            refreshNextBestAction()
            _userMessage.value = "Imported repository '${repo.name}' to Portfolio Projects!"
        }
    }

    fun toggleIntegration(provider: String, username: String) {
        viewModelScope.launch {
            repository.toggleIntegration(provider, username)
            refreshNextBestAction()
            _userMessage.value = "Integration state updated."
        }
    }

    // === FEATURE 1: JOB DESCRIPTION MATCHER ===
    fun selectJobPosting(posting: TargetJobPosting) {
        runMatch(posting) { owner -> repository.recalculateJobMatch(posting.id, owner) }
    }

    fun matchCustomJobDescription(
        company: String, title: String, level: String, minExp: Float, jdText: String
    ) {
        runMatch(null) { owner ->
            repository.analyzeCustomJobDescription(company, title, level, minExp, jdText, owner)
        }
    }

    private fun runMatch(posting: TargetJobPosting?, calculate: suspend (String) -> JobMatchResult) {
        val owner = repository.currentProfileOwner()
        if (owner == null) {
            _userMessage.value = "Sign in to match a job."
            return
        }
        val request = ++matchRequest
        _selectedJobPosting.value = posting
        _activeJobMatch.value = null
        viewModelScope.launch {
            _matchingJob.value = true
            try {
                val match = calculate(owner)
                if (request != matchRequest || owner != repository.currentProfileOwner() || match.userId != owner) return@launch
                _activeJobMatch.value = match
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request == matchRequest && owner == repository.currentProfileOwner()) {
                    _userMessage.value = "Couldn’t match this job. Check the requirements and try again."
                }
            } finally {
                if (request == matchRequest) _matchingJob.value = false
            }
        }
    }

    // === FEATURE 2: AI RESUME BULLET REWRITER ===
    fun analyzeResumeBullet(bulletText: String) {
        if (_bulletBusy.value && _bulletAnalysis.value != null) return
        clearBulletAnalysis()
        val owner = repository.currentAuditOwner()
        val source = latestResumeAudit.value?.takeIf { it.userId == owner }
        val role = userProfile.value?.takeIf { it.id == owner }?.targetRole ?: "Full Stack Engineer"
        val request = bulletRequest
        _bulletBusy.value = true
        bulletJob = viewModelScope.launch {
            try {
                val result = repository.analyzeBulletWithAi(bulletText, role)
                if (request != bulletRequest || owner != repository.currentAuditOwner()) return@launch
                bulletOwner = owner
                bulletSourceId = source?.id
                _bulletAnalysis.value = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request == bulletRequest && owner == repository.currentAuditOwner()) {
                    _userMessage.value = "Could not analyze the line. Please try again."
                }
            } finally {
                if (request == bulletRequest) _bulletBusy.value = false
            }
        }
    }

    fun clearBulletAnalysis() {
        ++bulletRequest
        bulletJob?.cancel()
        bulletJob = null
        bulletOwner = null
        bulletSourceId = null
        _bulletAnalysis.value = null
        _bulletBusy.value = false
    }

    fun applyBulletRewrite(originalBullet: String, newBulletText: String) {
        val owner = bulletOwner
        val sourceId = bulletSourceId
        val preview = _bulletAnalysis.value ?: return
        if (_bulletBusy.value) return
        if (owner == null || owner != repository.currentAuditOwner() || sourceId == null ||
            latestResumeAudit.value?.id != sourceId || preview.originalBullet != originalBullet ||
            preview.options.none { it.rewrittenText == newBulletText }) {
            _userMessage.value = "Analyze a complete line from the latest resume first."
            return
        }
        val request = bulletRequest
        _bulletBusy.value = true
        bulletJob = viewModelScope.launch {
            try {
                repository.applyBulletReplacement(originalBullet, newBulletText, owner, sourceId)
                if (request != bulletRequest || owner != repository.currentAuditOwner()) return@launch
                _bulletAnalysis.value = null
                _userMessage.value = "Updated one line in the saved resume analysis."
                refreshNextBestAction()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (request == bulletRequest && owner == repository.currentAuditOwner()) {
                    _userMessage.value = if (e is IllegalArgumentException) e.message
                        else "Couldn't confirm the update. Check the latest resume before retrying."
                }
            } finally {
                if (request == bulletRequest) _bulletBusy.value = false
            }
        }
    }

    // === FEATURE 3: CONVERSATIONAL PROBING INTERVIEW ===
    fun startConversationalInterview(session: InterviewSession) {
        if (_activeInterviewSession.value != null) return
        if (!repository.canStartConversationalInterview()) {
            _userMessage.value = "Sign in before starting an interview on this installation."
            return
        }
        _activeInterviewSession.value = session.copy(userId = repository.currentCareerStorageOwner())
        _interviewDraftText.value = ""
        _conversationalMessages.value = listOf(
            ConversationMessage(
                id = "init_msg",
                sender = "AI",
                content = """
                    Welcome to the Deep Technical Probing Interview session for **${session.roleTarget}** (${session.difficulty} Level).
                    
                    I will evaluate your initial system design and coding choices, and then pose context-aware follow-up challenges on concurrency, failure recovery, and architectural trade-offs.
                    
                    **Round 1 Question**:
                    ${BenchmarkCatalog.INTERVIEW_QUESTIONS.firstOrNull()?.questionText ?: "Describe how you architected your highest throughput distributed service, and how you handled data consistency across multiple services."}
                """.trimIndent(),
                timestamp = System.currentTimeMillis(),
                isProbingQuestion = true
            )
        )
    }

    private var conversationWriteInFlight = false

    private fun isCurrentInterview(session: InterviewSession): Boolean =
        _activeInterviewSession.value?.id == session.id &&
            session.userId == repository.currentCareerStorageOwner()

    fun updateInterviewDraft(sessionId: String, text: String) {
        val active = _activeInterviewSession.value?.takeIf { it.id == sessionId } ?: return
        if (conversationWriteInFlight || !isCurrentInterview(active)) return
        if (_conversationalMessages.value.lastOrNull { it.sender == "AI" }?.isProbingQuestion != true) return
        _interviewDraftText.value = text
    }

    fun submitConversationalTurn(sessionId: String, promptId: String, answerText: String) {
        val session = _activeInterviewSession.value?.takeIf { it.id == sessionId } ?: return
        if (answerText.isBlank() || conversationWriteInFlight ||
            session.userId != repository.currentCareerStorageOwner()
        ) return
        val prompts = _conversationalMessages.value.filter { it.sender == "AI" }
        val prompt = prompts.lastOrNull()?.takeIf { it.id == promptId && it.isProbingQuestion } ?: return
        _interviewDraftText.value = answerText
        conversationWriteInFlight = true
        _isAnalyzing.value = true
        viewModelScope.launch {
            val userMsg = ConversationMessage(
                id = "user_${session.id}_${prompts.size}",
                sender = "USER",
                content = answerText
            )
            _conversationalMessages.value = _conversationalMessages.value + userMsg

            try {
                val (aiReply, _) = repository.processInterviewProbingTurn(
                    session = session,
                    questionNumber = prompts.size,
                    question = prompt.content,
                    userAnswer = answerText,
                    isFollowUp = prompts.size > 1
                )
                if (isCurrentInterview(session)) {
                    _conversationalMessages.value = _conversationalMessages.value + aiReply
                    _interviewDraftText.value = ""
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isCurrentInterview(session)) {
                    _conversationalMessages.value = _conversationalMessages.value.filterNot { it.id == userMsg.id }
                    _userMessage.value = "Could not save interview response. Your answer is still here. Please try again."
                }
            } finally {
                conversationWriteInFlight = false
                _isAnalyzing.value = false
            }
        }
    }

    // === APPLICATION CRM ACTIONS ===
    internal fun currentApplicationDraftOwner(): String? =
        repository.currentCareerStorageOwner().takeUnless { it == "legacy_user" || it.isBlank() }

    internal fun openApplicationDraft() {
        if (!applicationDraftController.open()) {
            _userMessage.value = "Sign in to save applications in this workspace."
        }
    }

    internal fun editApplicationDraft(id: String, field: ApplicationDraftField, text: String) =
        applicationDraftController.edit(id, field, text)

    internal fun dismissApplicationDraft(id: String) = applicationDraftController.dismiss(id)

    internal fun saveApplicationDraft(id: String) {
        val submitted = applicationDraftController.beginSave(id) ?: return
        viewModelScope.launch {
            try {
                val added = repository.addJobApplication(submitted.toApplication())
                if (applicationDraftController.finishSave(submitted, succeeded = true)) {
                    _userMessage.value = if (added) "Job application saved." else "This application is already saved."
                }
            } catch (e: CancellationException) {
                applicationDraftController.finishSave(submitted, succeeded = false)
                throw e
            } catch (_: Exception) {
                if (applicationDraftController.finishSave(submitted, succeeded = false)) {
                    _userMessage.value = "Could not save application. Please try again."
                }
            }
        }
    }

    fun updateApplicationStage(app: JobApplication, newStage: String) {
        viewModelScope.launch {
            if (repository.updateJobApplicationStage(app, newStage) &&
                currentApplicationDraftOwner() == app.userId
            ) {
                _userMessage.value = "${app.company} advanced to $newStage."
            }
        }
    }

    fun deleteApplication(app: JobApplication) {
        viewModelScope.launch {
            if (repository.deleteJobApplication(app) && currentApplicationDraftOwner() == app.userId) {
                _userMessage.value = "Removed ${app.company} application."
            }
        }
    }

    // === CODING SANDBOX ACTIONS ===
    fun toggleCodingChallenge(challengeId: String) {
        viewModelScope.launch {
            repository.toggleCodingChallengeCompletion(challengeId)
            _userMessage.value = "Updated coding challenge status."
        }
    }

    // === PEER MATCHING ACTIONS ===
    fun bookPeerSession(peer: PeerMatch) {
        viewModelScope.launch {
            _userMessage.value = "Peer scheduling is not connected. No session or calendar invitation was created."
        }
    }

    // === SPRINT ACTIONS ===
    fun toggleSprintMilestone(sprintId: String, milestoneIndex: Int) {
        viewModelScope.launch {
            repository.toggleSprintMilestone(sprintId, milestoneIndex)
            _userMessage.value = "Sprint milestone progress updated."
        }
    }

    fun generateSkillSprintFromGap(gapId: Long) {
        viewModelScope.launch {
            val created = repository.generateSkillSprintFromGap(gapId)
            _userMessage.value = if (created) {
                "A practice sprint was generated from your saved skill gap."
            } else {
                "No new sprint was created. Refresh career analysis or check whether this gap already has a sprint."
            }
        }
    }

    fun claimSprintReward(sprintId: String) {
        viewModelScope.launch {
            val claimed = repository.claimSprintReward(sprintId)
            _userMessage.value = if (claimed) {
                "Sprint completion recorded as self-reported; no external proof was verified."
            } else {
                "Complete every sprint milestone before marking the sprint complete."
            }
        }
    }

    // === RESUME IMPORTER, PDF UPLOADER & PARSER ===
    fun setDragHovering(isHovering: Boolean) {
        if (_resumeUploadState.value is ResumeUploadState.Idle || _resumeUploadState.value is ResumeUploadState.DragHover) {
            _resumeUploadState.value = if (isHovering) ResumeUploadState.DragHover(true) else ResumeUploadState.Idle
        }
    }

    fun resetResumeUploadState() {
        _resumeUploadState.value = ResumeUploadState.Idle
    }

    fun retryLastPdfUpload(context: android.content.Context) {
        val uri = lastUploadedUri
        if (uri != null) {
            importResumeFromPdfUri(uri, context)
        } else {
            _resumeUploadState.value = ResumeUploadState.Idle
        }
    }

    fun importResumeFromPdfUri(uri: android.net.Uri, context: android.content.Context) {
        val expectedOwner = repository.currentProfileOwner()
        if (expectedOwner == null) {
            _userMessage.value = "Sign in before importing a resume on this installation."
            return
        }
        lastUploadedUri = uri
        viewModelScope.launch {
            _isAnalyzing.value = true
            _resumeUploadState.value = ResumeUploadState.Processing(
                fileName = "Scanning Document...",
                step = "Reading PDF file & inspecting streams...",
                progress = 0.25f,
                details = "Opening native PDF render descriptors"
            )
            _userMessage.value = "Extracting text from PDF resume..."
            try {
                // Step 1: Extract text from PDF URI
                val result = PdfResumeExtractor.extractFromUri(context, uri)
                if (result.isSuccess && result.rawText.isNotBlank()) {
                    _resumeUploadState.value = ResumeUploadState.Processing(
                        fileName = result.fileName,
                        step = "Extracting resume skills, roles and experience...",
                        progress = 0.65f,
                        details = "Recognizing technical competencies & career metrics"
                    )

                    val parsed = ResumeParser.parseResumeWithAi(result.rawText)
                    
                    _resumeUploadState.value = ResumeUploadState.Processing(
                        fileName = result.fileName,
                        step = "Calculating resume fit estimate and skill matrix...",
                        progress = 0.90f,
                        details = "Running keyword density and readability audits"
                    )

                    val pdfInfo = UploadedPdfInfo(
                        fileName = result.fileName,
                        fileSizeFormatted = result.fileSizeFormatted,
                        pageCount = result.pageCount,
                        charCount = result.characterCount,
                        rawText = result.rawText,
                        parsedData = parsed,
                        isAiEnhanced = parsed.aiParsed
                    )
                    val currentProfile = repository.profileSnapshotForOwner(expectedOwner)
                    _uploadedPdfInfo.value = pdfInfo
                    val updatedProfile = currentProfile.copy(
                        fullName = parsed.profileNameOrExisting(currentProfile.fullName),
                        email = parsed.email,
                        targetRole = parsed.targetRole,
                        headline = parsed.headline,
                        bio = parsed.bio,
                        education = parsed.education,
                        experienceYears = parsed.experienceYears
                    )
                    repository.updateProfile(updatedProfile)

                    parsed.skillsDetected.forEach { skillName ->
                        repository.addOrUpdateUserSkill(
                            UserSkill(
                                skillName = skillName,
                                category = "PDF Extracted",
                                proficiencyLevel = 4,
                                verified = false,
                                source = "pdf_parsed"
                            ), expectedOwner = expectedOwner
                        )
                    }

                    repository.analyzeResumeText(
                        rawText = parsed.rawText,
                        filename = result.fileName,
                        expectedOwner = expectedOwner
                    )
                    if (repository.currentProfileOwner() != expectedOwner) return@launch
                    repository.recalibrateAudit(expectedOwner)
                    refreshNextBestAction()
                    
                    _resumeUploadState.value = ResumeUploadState.Success(
                        info = pdfInfo,
                        message = "PDF '${result.fileName}' parsed. Resume fit estimate updated."
                    )
                    _userMessage.value = "PDF '${result.fileName}' uploaded and parsed successfully. Resume fit estimate updated."
                } else {
                    val errMsg = result.errorMessage ?: "Could not extract text. Ensure file is not scanned-image only."
                    _resumeUploadState.value = ResumeUploadState.Error(
                        errorMessage = errMsg,
                        reasonCode = "TEXT_EXTRACTION_EMPTY"
                    )
                    _userMessage.value = "Could not extract text: $errMsg"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (repository.currentProfileOwner() != expectedOwner) return@launch
                val errMsg = e.localizedMessage ?: "Failed to process PDF resume"
                _resumeUploadState.value = ResumeUploadState.Error(
                    errorMessage = errMsg,
                    reasonCode = "EXCEPTION"
                )
                _userMessage.value = "PDF upload error: $errMsg"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun importResumeFromSamplePdf(sample: SamplePdfResume) {
        val expectedOwner = repository.currentProfileOwner()
        if (expectedOwner == null) {
            _userMessage.value = "Sign in before importing a resume on this installation."
            return
        }
        viewModelScope.launch {
            _isAnalyzing.value = true
            _resumeUploadState.value = ResumeUploadState.Processing(
                fileName = sample.fileName,
                step = "Loading preloaded candidate profile...",
                progress = 0.50f,
                details = "Simulating enterprise PDF extraction"
            )
            _userMessage.value = "Loading sample PDF: ${sample.fileName}..."
            try {
                val parsed = ResumeParser.parseResumeWithAi(sample.rawContent)
                val pdfInfo = UploadedPdfInfo(
                    fileName = sample.fileName,
                    fileSizeFormatted = sample.fileSizeFormatted,
                    pageCount = sample.pageCount,
                    charCount = sample.rawContent.length,
                    rawText = sample.rawContent,
                    parsedData = parsed,
                    isAiEnhanced = parsed.aiParsed
                )
                val currentProfile = repository.profileSnapshotForOwner(expectedOwner)
                _uploadedPdfInfo.value = pdfInfo
                val updatedProfile = currentProfile.copy(
                    fullName = parsed.profileNameOrExisting(currentProfile.fullName),
                    email = parsed.email,
                    targetRole = parsed.targetRole,
                    headline = parsed.headline,
                    bio = parsed.bio,
                    education = parsed.education,
                    experienceYears = parsed.experienceYears
                )
                repository.updateProfile(updatedProfile)

                parsed.skillsDetected.forEach { skillName ->
                    repository.addOrUpdateUserSkill(
                        UserSkill(
                            skillName = skillName,
                            category = "PDF Extracted",
                            proficiencyLevel = 4,
                            verified = false,
                            source = "sample_pdf"
                        ), expectedOwner = expectedOwner
                    )
                }

                repository.analyzeResumeText(
                    rawText = parsed.rawText,
                    filename = sample.fileName,
                    expectedOwner = expectedOwner
                )
                if (repository.currentProfileOwner() != expectedOwner) return@launch
                repository.recalibrateAudit(expectedOwner)
                refreshNextBestAction()

                _resumeUploadState.value = ResumeUploadState.Success(
                    info = pdfInfo,
                    message = "Sample candidate '${sample.fileName}' loaded successfully."
                )
                _userMessage.value = "Sample PDF '${sample.fileName}' loaded and analyzed. Resume fit estimate updated."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (repository.currentProfileOwner() != expectedOwner) return@launch
                _resumeUploadState.value = ResumeUploadState.Error(
                    errorMessage = e.localizedMessage ?: "Failed to parse sample PDF",
                    reasonCode = "SAMPLE_PARSE_ERROR"
                )
                _userMessage.value = "Error parsing sample: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun clearUploadedPdf() {
        _uploadedPdfInfo.value = null
        _resumeUploadState.value = ResumeUploadState.Idle
        lastUploadedUri = null
    }

    fun importResumeFromText(rawText: String) {
        val expectedOwner = repository.currentProfileOwner()
        if (expectedOwner == null) {
            _userMessage.value = "Sign in before importing a resume on this installation."
            return
        }
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val parsed = ResumeParser.parseResumeWithAi(rawText)
                val currentProfile = repository.profileSnapshotForOwner(expectedOwner)
                repository.updateProfile(currentProfile.copy(
                    fullName = parsed.profileNameOrExisting(currentProfile.fullName),
                    email = parsed.email,
                    targetRole = parsed.targetRole,
                    headline = parsed.headline,
                    bio = parsed.bio,
                    education = parsed.education,
                    experienceYears = parsed.experienceYears
                ))
                parsed.skillsDetected.forEach { skillName ->
                    repository.addOrUpdateUserSkill(
                        UserSkill(skillName = skillName, category = "Imported Skills", proficiencyLevel = 4,
                            verified = false, source = "resume_parsed"), expectedOwner = expectedOwner
                    )
                }
                repository.analyzeResumeText(rawText = parsed.rawText, filename = "Imported_Resume.txt",
                    expectedOwner = expectedOwner)
                if (repository.currentProfileOwner() == expectedOwner) {
                    refreshNextBestAction()
                    _userMessage.value = "Resume successfully imported and parsed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (repository.currentProfileOwner() == expectedOwner) {
                    _userMessage.value = "Resume import did not complete. Check the source and retry."
                }
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    // === RECRUITER OUTREACH & COVER LETTER GENERATION ===
    fun generateOutreachForApplication(app: JobApplication): GeneratedOutreachLetter {
        val profile = userProfile.value?.takeIf { it.id == app.userId } ?: UserProfile(id = app.userId)
        val skills = userSkills.value.filter { it.userId == app.userId }.map { it.skillName }
        return AiCareerAssistant.generateOutreachAndCoverLetter(app, profile, skills)
    }

    // === REMINDER NOTIFICATION SIMULATION ===
    fun scheduleInterviewReminder(app: JobApplication, timeframe: String = "24h") {
        viewModelScope.launch {
            if (currentApplicationDraftOwner() == app.userId) {
                _userMessage.value = "Push reminder set for ${app.company} interview ($timeframe before session)."
            }
        }
    }

    // === FIREBASE AUTH, EMAIL SIGN-IN & REGISTRATION ===
    private var authOperationInFlight = false
    private var authGeneration = 0L

    private fun performAuthentication(
        successMessage: String,
        suppliedName: String? = null,
        action: suspend () -> Result<AuthUserState>
    ) {
        if (authOperationInFlight) return
        authOperationInFlight = true
        val generation = ++authGeneration
        _isAnalyzing.value = true
        viewModelScope.launch {
            try {
                val result = action()
                if (generation != authGeneration) return@launch
                val user = result.getOrNull()
                val uid = user?.uid
                if (!result.isSuccess || user?.isAuthenticated != true || uid.isNullOrBlank() ||
                    authManager.getAuthenticatedUserId() != uid
                ) {
                    _userMessage.value = if (authManager.isFirebaseConfigured())
                        "Authentication did not complete. Check your credentials and connection."
                    else "Authentication unavailable: Firebase Auth is not configured on this device."
                    return@launch
                }
                val authenticatedUser = checkNotNull(user)
                val stored = repository.storeAuthenticatedProfileIdentity(
                    uid, suppliedName?.takeIf { it.isNotBlank() } ?: authenticatedUser.displayName, authenticatedUser.email
                )
                if (generation != authGeneration || authManager.getAuthenticatedUserId() != uid) return@launch
                if (!stored) {
                    _userMessage.value = "Signed-in account profile could not be confirmed. Please retry."
                    return@launch
                }
                _userMessage.value = successMessage
                triggerCloudSync(expectedUid = uid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == authGeneration) {
                    _userMessage.value = "Authentication or profile setup did not finish. Check your account status and retry."
                }
            } finally {
                authOperationInFlight = false
                _isAnalyzing.value = false
            }
        }
    }

    fun signInWithEmail(email: String, pass: String) =
        performAuthentication("Signed in successfully.") { authManager.signInWithEmailAndPassword(email, pass) }

    fun signUpWithEmail(name: String, email: String, pass: String) =
        performAuthentication("Account created successfully.", suppliedName = name) {
            authManager.signUpWithEmailAndPassword(name, email, pass)
        }

    fun signInWithGoogle(webClientId: String? = null, presentationContext: android.content.Context = getApplication<Application>()) =
        performAuthentication("Signed in with Google.") { authManager.signInWithGoogle(webClientId, presentationContext) }

    fun signOut() {
        // Do not publish a stale successful sign-in or sync after a user asks to leave.
        authGeneration++
        val result = authManager.signOut()
        _cloudSyncStatus.value = CloudSyncStatus()
        _userMessage.value = if (result.isSuccess)
            "Signed out. Local Room database remains on this device."
        else "Could not verify account sign-out. Please retry."
    }

    // === CLOUD FIRESTORE PERSISTENCE & SYNC ===
    fun triggerCloudSync(expectedUid: String? = null) {
        val capturedOwner = CloudSyncOwner.capture(authManager::getAuthenticatedUserId)
        if (expectedUid != null && capturedOwner?.owns(expectedUid) != true) return
        viewModelScope.launch {
            _cloudSyncStatus.value = _cloudSyncStatus.value.copy(isSyncing = true, syncStatus = "Syncing with Cloud Firestore...")
            val profile = userProfile.value ?: UserProfile()
            val apps = jobApplications.value
            val skills = userSkills.value
            val currentProjects = projects.value
            val currentInterviews = interviews.value
            val result = syncManager.triggerFullCloudSync(
                profile = profile,
                apps = apps,
                skills = skills,
                projects = currentProjects,
                interviews = currentInterviews,
                owner = capturedOwner
            )
            // A late outcome from a previous account must not replace the current workspace status.
            if (capturedOwner != null && runCatching { capturedOwner.requireCurrentUid() }.isFailure) return@launch
            _cloudSyncStatus.value = result
            _userMessage.value = result.syncStatus
        }
    }

    // === GEMINI 3.5 FLASH SEARCH GROUNDING MARKET INTEL ===
    fun querySearchGrounding(prompt: String) {
        viewModelScope.launch {
            _isSearchingGrounding.value = true
            try {
                val result = SearchGroundingService.queryMarketIntelligence(prompt)
                _searchGroundedResult.value = result
                _userMessage.value = if (result.isLiveSearch) {
                    "Google Search Grounded intelligence fetched via gemini-3.5-flash (${result.sources.size} web sources cited)"
                } else {
                    "Live market research is unavailable; no current data retrieved."
                }
            } catch (e: Exception) {
                _userMessage.value = "Search Grounding error: ${e.message}"
            } finally {
                _isSearchingGrounding.value = false
            }
        }
    }

    fun fetchCompanyInterviewIntel(company: String) {
        val role = userProfile.value?.targetRole ?: "Senior Software Engineer"
        viewModelScope.launch {
            _isSearchingGrounding.value = true
            try {
                val result = SearchGroundingService.fetchCompanyInterviewIntel(company, role)
                _searchGroundedResult.value = result
                _userMessage.value = "Live interview research for $company is unavailable."
            } catch (e: Exception) {
                _userMessage.value = "Error fetching company intel: ${e.message}"
            } finally {
                _isSearchingGrounding.value = false
            }
        }
    }

    fun fetchLiveCompensationIntel(role: String = "Staff Software Engineer", location: String = "San Francisco, CA", level: String = "L6 / Senior Staff") {
        viewModelScope.launch {
            _isSearchingGrounding.value = true
            try {
                val result = SearchGroundingService.fetchCompensationBenchmarks(role, location, level)
                _searchGroundedResult.value = result
                _userMessage.value = "Live compensation research for $level in $location is unavailable."
            } catch (e: Exception) {
                _userMessage.value = "Error fetching compensation intel: ${e.message}"
            } finally {
                _isSearchingGrounding.value = false
            }
        }
    }

    fun fetchLiveTrendingTechSkills() {
        viewModelScope.launch {
            _isSearchingGrounding.value = true
            try {
                val result = SearchGroundingService.fetchTrendingTechSkills()
                _searchGroundedResult.value = result
                _userMessage.value = "Live technology trends are unavailable."
            } catch (e: Exception) {
                _userMessage.value = "Error fetching tech trends: ${e.message}"
            } finally {
                _isSearchingGrounding.value = false
            }
        }
    }

    fun saveCustomGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            if (apiKey.isNotBlank()) {
                _userMessage.value = "Gemini is disabled; no new provider key was stored."
                return@launch
            }
            userPreferencesManager.setCustomGeminiApiKey("")
            _geminiConnectivityResult.value = null
            _userMessage.value = "Legacy Gemini key cleared."
        }
    }

    fun verifyGeminiConnection() {
        viewModelScope.launch {
            _isCheckingGeminiConnectivity.value = true
            try {
                _geminiConnectivityResult.value = GeminiClient.verifyConnectivity()
            } catch (_: Exception) {
                _geminiConnectivityResult.value = GeminiConnectivityResult(
                    configured = hasCustomGeminiApiKey.value,
                    reachable = false,
                    model = "disabled",
                    latencyMs = null,
                    message = "Gemini is disabled."
                )
            } finally {
                _isCheckingGeminiConnectivity.value = false
            }
        }
    }

    // === FEATURE 8: OPPORTUNITIES (CERTIFICATES, HACKATHONS, FELLOWSHIPS) ===
    fun setOpportunityCategoryFilter(category: String) {
        _selectedOpportunityCategory.value = category
    }

    fun setOpportunitySearchQuery(query: String) {
        _opportunitySearchQuery.value = query
    }

    fun selectOpportunity(opp: CareerOpportunity?) {
        _selectedOpportunity.value = opp
    }

    fun updateOpportunityStatus(opportunityId: String, newStatus: String) {
        viewModelScope.launch {
            repository.updateOpportunityStatus(opportunityId, newStatus)
            _selectedOpportunity.value?.let { current ->
                if (current.id == opportunityId) {
                    _selectedOpportunity.value = current.copy(status = newStatus)
                }
            }
            _userMessage.value = "Updated status to $newStatus"
        }
    }

    fun toggleOpportunityBookmark(opportunityId: String) {
        viewModelScope.launch {
            val opp = opportunities.value.find { it.id == opportunityId }
            if (opp != null) {
                val newStatus = if (opp.status == "BOOKMARKED") "EXPLORING" else "BOOKMARKED"
                repository.updateOpportunityStatus(opportunityId, newStatus)
                if (_selectedOpportunity.value?.id == opportunityId) {
                    _selectedOpportunity.value = _selectedOpportunity.value?.copy(status = newStatus)
                }
                _userMessage.value = if (newStatus == "BOOKMARKED") "Added to saved opportunities" else "Removed from saved opportunities"
            }
        }
    }

    fun updateOpportunityNotes(opportunityId: String, notes: String) {
        viewModelScope.launch {
            repository.updateOpportunityNotes(opportunityId, notes)
            if (_selectedOpportunity.value?.id == opportunityId) {
                _selectedOpportunity.value = _selectedOpportunity.value?.copy(userNotes = notes)
            }
            _userMessage.value = "Notes saved."
        }
    }

    fun toggleOpportunityReminder(opportunityId: String, reminderSet: Boolean) {
        viewModelScope.launch {
            repository.toggleOpportunityReminder(opportunityId, reminderSet)
            if (_selectedOpportunity.value?.id == opportunityId) {
                _selectedOpportunity.value = _selectedOpportunity.value?.copy(reminderSet = reminderSet)
            }
            _userMessage.value = if (reminderSet) "Deadline reminder enabled" else "Reminder disabled"
        }
    }

    fun addCustomOpportunity(
        title: String,
        category: String,
        provider: String,
        officialUrl: String,
        registrationUrl: String = "",
        syllabusUrl: String = "",
        costOrPrize: String = "Free",
        difficulty: String = "Intermediate",
        mode: String = "Online / Remote",
        description: String = "",
        skills: List<String> = emptyList()
    ) {
        viewModelScope.launch {
            val newOpp = CareerOpportunity(
                id = "custom_opp_${UUID.randomUUID().toString().take(8)}",
                title = title.trim(),
                category = category,
                providerOrHost = provider.trim(),
                description = description.trim(),
                officialUrl = officialUrl.trim(),
                registrationUrl = if (registrationUrl.isNotBlank()) registrationUrl.trim() else officialUrl.trim(),
                syllabusOrDocsUrl = syllabusUrl.trim(),
                costOrPrize = costOrPrize.trim(),
                difficulty = difficulty,
                mode = mode,
                skillsTargeted = skills,
                status = "BOOKMARKED",
                matchScore = 90
            )
            repository.addCustomOpportunity(newOpp)
            _selectedOpportunity.value = newOpp
            _userMessage.value = "Added custom opportunity: ${newOpp.title}"
        }
    }
}



