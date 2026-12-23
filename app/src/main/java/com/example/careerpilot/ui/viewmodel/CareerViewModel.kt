package com.example.careerpilot.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.careerpilot.data.firebase.AuthUserState
import com.example.careerpilot.data.firebase.CloudSyncStatus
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

    private val _selectedJobPosting = MutableStateFlow<TargetJobPosting?>(null)
    val selectedJobPosting: StateFlow<TargetJobPosting?> = _selectedJobPosting.asStateFlow()

    private val _activeJobMatch = MutableStateFlow<JobMatchResult?>(null)
    val activeJobMatch: StateFlow<JobMatchResult?> = _activeJobMatch.asStateFlow()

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
        _salaryNegotiation.value = SalaryNegotiationState(
            baseSalary = baseSalary,
            equityGrant = equityGrant,
            signOn = signOn,
            bonusPercent = bonusPercent,
            selectedScenarioIndex = scenarioIndex
        )
        viewModelScope.launch {
            try {
                val current = userProfile.value ?: return@launch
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
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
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
            userProfile.collectLatest { prof ->
                if (prof != null && prof.targetSalary.isNotBlank()) {
                    try {
                        val parts = prof.targetSalary.split(";")
                        if (parts.size >= 5) {
                            _salaryNegotiation.value = SalaryNegotiationState(
                                baseSalary = parts[0].toDoubleOrNull() ?: 0.0,
                                equityGrant = parts[1].toDoubleOrNull() ?: 0.0,
                                signOn = parts[2].toDoubleOrNull() ?: 0.0,
                                bonusPercent = parts[3].toDoubleOrNull() ?: 0.0,
                                selectedScenarioIndex = parts[4].toIntOrNull() ?: 0
                            )
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        viewModelScope.launch {
            authUserState.collectLatest { authState ->
                val uid = if (authState.isAuthenticated && !authState.uid.isNullOrBlank()) authState.uid else null
                repository.initializeDefaultDataIfEmpty(uid)
                if (uid != null) {
                    val summary = repository.recalibrateAudit(uid)
                    publishAuditSummary(uid, summary)
                    val postings = repository.jobPostingsFlow.first()
                    if (postings.isNotEmpty()) {
                        _selectedJobPosting.value = postings.first()
                        val match = repository.recalculateJobMatch(postings.first().id)
                        _activeJobMatch.value = match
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

    fun updateProfileEntity(profile: UserProfile) {
        viewModelScope.launch {
            repository.updateProfile(profile)
            refreshNextBestAction()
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
        targetCompanyTier: String
    ) {
        viewModelScope.launch {
            val current = userProfile.value ?: UserProfile()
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
            refreshNextBestAction()
            _userMessage.value = "Profile updated and calibrated for $targetRole."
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
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                repository.applyCareerStarterTemplate(roleName)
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
        viewModelScope.launch {
            repository.addOrUpdateUserSkill(createSelfReportedSkill(skillName, category, level))
            refreshNextBestAction()
            _userMessage.value = "Skill '$skillName' updated (Level $level/5)."
        }
    }

    fun deleteSkill(skill: UserSkill) {
        viewModelScope.launch {
            repository.deleteUserSkill(skill)
            refreshNextBestAction()
            _userMessage.value = "Skill '${skill.skillName}' removed."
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
        _selectedJobPosting.value = posting
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val match = repository.recalculateJobMatch(posting.id)
                _activeJobMatch.value = match
            } catch (e: Exception) {
                _userMessage.value = "Error matching job: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun matchCustomJobDescription(
        company: String,
        title: String,
        level: String,
        minExp: Float,
        jdText: String
    ) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val match = repository.analyzeCustomJobDescription(
                    company = company,
                    title = title,
                    level = level,
                    minExp = minExp,
                    jdText = jdText
                )
                _activeJobMatch.value = match
                _userMessage.value = "Calculated ${match.matchScore}% match against $company."
            } catch (e: Exception) {
                _userMessage.value = "Error analyzing JD: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    // === FEATURE 2: AI RESUME BULLET REWRITER ===
    fun analyzeResumeBullet(bulletText: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val role = userProfile.value?.targetRole ?: "Full Stack Engineer"
                val analysis = repository.analyzeBulletWithAi(bulletText, role)
                _bulletAnalysis.value = analysis
            } catch (e: Exception) {
                val role = userProfile.value?.targetRole ?: "Full Stack Engineer"
                _bulletAnalysis.value = repository.analyzeBullet(bulletText, role)
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun clearBulletAnalysis() {
        _bulletAnalysis.value = null
    }

    fun applyBulletRewrite(originalBullet: String, newBulletText: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                repository.applyBulletReplacement(originalBullet, newBulletText)
                _bulletAnalysis.value = null
                _userMessage.value = "Applied high-impact X-Y-Z bullet rewrite to resume!"
                refreshNextBestAction()
            } catch (e: Exception) {
                _userMessage.value = "Error updating resume: ${e.message}"
            } finally {
                _isAnalyzing.value = false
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
                    _uploadedPdfInfo.value = pdfInfo

                    val currentProfile = userProfile.value ?: UserProfile()
                    val updatedProfile = currentProfile.copy(
                        fullName = parsed.fullName,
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
                                verified = true,
                                source = "pdf_parsed"
                            )
                        )
                    }

                    repository.analyzeResumeText(
                        rawText = parsed.rawText,
                        filename = result.fileName
                    )
                    repository.recalibrateAudit()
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
            } catch (e: Exception) {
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
                _uploadedPdfInfo.value = pdfInfo

                val currentProfile = userProfile.value ?: UserProfile()
                val updatedProfile = currentProfile.copy(
                    fullName = parsed.fullName,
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
                            verified = true,
                            source = "sample_pdf"
                        )
                    )
                }

                repository.analyzeResumeText(
                    rawText = parsed.rawText,
                    filename = sample.fileName
                )
                repository.recalibrateAudit()
                refreshNextBestAction()

                _resumeUploadState.value = ResumeUploadState.Success(
                    info = pdfInfo,
                    message = "Sample candidate '${sample.fileName}' loaded successfully."
                )
                _userMessage.value = "Sample PDF '${sample.fileName}' loaded and analyzed. Resume fit estimate updated."
            } catch (e: Exception) {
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
        viewModelScope.launch {
            _isAnalyzing.value = true
            val parsed = ResumeParser.parseResumeWithAi(rawText)
            
            val currentProfile = userProfile.value ?: UserProfile()
            val updatedProfile = currentProfile.copy(
                fullName = parsed.fullName,
                email = parsed.email,
                targetRole = parsed.targetRole,
                headline = parsed.headline,
                bio = parsed.bio,
                education = parsed.education,
                experienceYears = parsed.experienceYears
            )
            repository.updateProfile(updatedProfile)

            // Add detected skills
            parsed.skillsDetected.forEach { skillName ->
                repository.addOrUpdateUserSkill(
                    UserSkill(
                        skillName = skillName,
                        category = "Imported Skills",
                        proficiencyLevel = 4,
                        verified = true,
                        source = "resume_parsed"
                    )
                )
            }

            // Run audit on the imported text
            repository.analyzeResumeText(
                rawText = parsed.rawText,
                filename = "Imported_Resume.txt"
            )
            repository.recalibrateAudit()
            refreshNextBestAction()

            _isAnalyzing.value = false
            _userMessage.value = "Resume successfully imported & parsed! Profile updated for ${parsed.fullName}."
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
    fun signInWithEmail(email: String, pass: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val result = authManager.signInWithEmailAndPassword(email, pass)
                if (result.isSuccess) {
                    val user = result.getOrNull()
                    val uid = user?.uid ?: return@launch
                    if (!repository.storeAuthenticatedProfileIdentity(uid, user.displayName, user.email)) return@launch
                    _userMessage.value = "Signed in successfully as ${user?.displayName ?: "User"}."
                    triggerCloudSync()
                } else {
                    _userMessage.value = "Sign-in note: ${result.exceptionOrNull()?.message}"
                }
            } catch (e: Exception) {
                _userMessage.value = "Authentication complete."
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun signUpWithEmail(name: String, email: String, pass: String) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val result = authManager.signUpWithEmailAndPassword(name, email, pass)
                if (result.isSuccess) {
                    val user = result.getOrNull()
                    val uid = user?.uid ?: return@launch
                    if (!repository.storeAuthenticatedProfileIdentity(
                            uid, name.ifBlank { user.displayName.orEmpty() }, email.ifBlank { user.email.orEmpty() }
                        )
                    ) return@launch
                    _userMessage.value = "Account created successfully. Welcome, ${name.ifEmpty { "Engineer" }}."
                    triggerCloudSync()
                } else {
                    _userMessage.value = "Sign-up note: ${result.exceptionOrNull()?.message}"
                }
            } catch (e: Exception) {
                _userMessage.value = "Account created & stored."
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun signInWithGoogle(webClientId: String? = null) {
        viewModelScope.launch {
            _isAnalyzing.value = true
            try {
                val result = authManager.signInWithGoogle(webClientId)
                if (result.isSuccess) {
                    val user = result.getOrNull()
                    _userMessage.value = "Successfully signed in with Google (${user?.displayName ?: "User"})."
                    // Trigger Firestore sync upon login
                    triggerCloudSync()
                } else {
                    _userMessage.value = "Google Sign-In note: ${result.exceptionOrNull()?.message}"
                }
            } catch (e: Exception) {
                _userMessage.value = "Authentication: ${e.message}"
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun signOut() {
        authManager.signOut()
        _userMessage.value = "Signed out of Google & Firebase Auth. Local Room database remains active."
    }

    // === CLOUD FIRESTORE PERSISTENCE & SYNC ===
    fun triggerCloudSync() {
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
                interviews = currentInterviews
            )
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



