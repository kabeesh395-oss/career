package com.example.careerpilot.data.firebase

import android.content.Context
import android.util.Log
import com.example.careerpilot.data.local.CareerDao
import com.example.careerpilot.data.model.*
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class CloudSyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncTimestamp: String = "Never",
    val itemsSynced: Int = 0,
    val itemsDownloaded: Int = 0,
    val syncStatus: String = "Ready for Firestore cloud sync",
    val isSuccess: Boolean = true,
    val errorMessage: String? = null
)

class FirestoreSyncManager(
    private val authManager: FirebaseAuthManager,
    private val dao: CareerDao? = null,
    private val context: Context? = null
) {

    private fun getFirestoreSafe(): FirebaseFirestore? {
        return try {
            val app = try {
                if (context != null && FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                FirebaseApp.getInstance()
            } catch (_: Throwable) {
                null
            }

            val dbId = try {
                val ctx = context ?: app?.applicationContext
                if (ctx != null) {
                    val resId = ctx.resources.getIdentifier("firestore_database_id", "string", ctx.packageName)
                    if (resId != 0) ctx.getString(resId) else null
                } else null
            } catch (_: Throwable) {
                null
            }

            if (app != null && !dbId.isNullOrBlank() && dbId != "(default)") {
                FirebaseFirestore.getInstance(app, dbId)
            } else if (app != null) {
                FirebaseFirestore.getInstance(app)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (e: Throwable) {
            Log.w("FirestoreSync", "Firestore not available / not configured: ${e.message}")
            null
        }
    }

    /**
     * Check whether Firebase is initialized and available
     */
    fun isCloudConfigured(): Boolean = getFirestoreSafe() != null

    private fun captureCloudSyncOwner(): CloudSyncOwner? =
        CloudSyncOwner.capture(authManager::getAuthenticatedUserId)

    /**
     * Sync User Profile to Cloud Firestore
     */
    private suspend fun syncProfileToCloud(
        profile: UserProfile,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Boolean {
        val userId = owner.requireCurrentUid()
        return try {
            val profileMap = mapOf(
                "id" to profile.id,
                "fullName" to profile.fullName,
                "headline" to profile.headline,
                "email" to profile.email,
                "targetRole" to profile.targetRole,
                "targetIndustry" to profile.targetIndustry,
                "targetSalary" to profile.targetSalary,
                "targetCompanyTier" to profile.targetCompanyTier,
                "location" to profile.location,
                "bio" to profile.bio,
                "education" to profile.education,
                "experienceYears" to profile.experienceYears,
                "readinessScore" to (profile.readinessScore ?: 70),
                "updatedAt" to System.currentTimeMillis()
            )
            owner.requireCurrentUid()
            fs.collection("users").document(userId)
                .collection("profile").document("current")
                .set(profileMap, SetOptions.merge())
                .await()
            Log.d("FirestoreSync", "User profile synced to Firestore: $userId")
            true
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "Profile sync note: ${e.message}")
            false
        }
    }

    /**
     * Sync Job Application to Cloud Firestore
     */
    private suspend fun syncJobApplicationToCloud(
        app: JobApplication,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Boolean {
        val userId = owner.requireCurrentUid()
        return try {
            val appMap = mapOf(
                "id" to app.id,
                "company" to app.company,
                "roleTitle" to app.roleTitle,
                "location" to app.location,
                "salaryOffered" to app.salaryOffered,
                "stage" to app.stage,
                "appliedDate" to app.appliedDate,
                "matchScore" to app.matchScore,
                "notes" to app.notes,
                "interviewDate" to app.interviewDate,
                "updatedAt" to System.currentTimeMillis()
            )
            owner.requireCurrentUid()
            fs.collection("users").document(userId)
                .collection("applications").document(app.id)
                .set(appMap, SetOptions.merge())
                .await()
            Log.d("FirestoreSync", "Application synced to Firestore: ${app.id}")
            true
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "App sync note: ${e.message}")
            false
        }
    }

    /**
     * Sync Interview Session to Cloud Firestore
     */
    private suspend fun syncInterviewSessionToCloud(
        session: InterviewSession,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Boolean {
        val userId = owner.requireCurrentUid()
        return try {
            val sessionMap = mapOf(
                "id" to session.id,
                "roleTarget" to session.roleTarget,
                "difficulty" to session.difficulty,
                "overallScore" to session.overallScore,
                "feedbackSummary" to session.feedbackSummary,
                "createdAt" to session.createdAt,
                "totalQuestions" to session.totalQuestions,
                "completedQuestions" to session.completedQuestions,
                "status" to session.status,
                "updatedAt" to System.currentTimeMillis()
            )
            owner.requireCurrentUid()
            fs.collection("users").document(userId)
                .collection("interviews").document(session.id)
                .set(sessionMap, SetOptions.merge())
                .await()
            Log.d("FirestoreSync", "Interview synced to Firestore: ${session.id}")
            true
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "Interview sync note: ${e.message}")
            false
        }
    }

    /**
     * Sync all user skills to Cloud Firestore
     */
    private suspend fun syncSkillsToCloud(
        skills: List<UserSkill>,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Boolean {
        val userId = owner.requireCurrentUid()
        return try {
            val batch = fs.batch()
            val collection = fs.collection("users").document(userId).collection("skills")

            skills.forEach { skill ->
                val docRef = collection.document(skill.skillName.replace("/", "_"))
                val data = mapOf(
                    "skillName" to skill.skillName,
                    "category" to skill.category,
                    "proficiencyLevel" to skill.proficiencyLevel,
                    "verified" to skill.verified,
                    "source" to skill.source,
                    "updatedAt" to System.currentTimeMillis()
                )
                batch.set(docRef, data, SetOptions.merge())
            }
            owner.requireCurrentUid()
            batch.commit().await()
            Log.d("FirestoreSync", "Batch synced ${skills.size} skills to Firestore.")
            true
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "Skills sync note: ${e.message}")
            false
        }
    }

    /**
     * Sync Portfolio Projects to Cloud Firestore
     */
    private suspend fun syncProjectsToCloud(
        projects: List<PortfolioProject>,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Boolean {
        val userId = owner.requireCurrentUid()
        return try {
            val batch = fs.batch()
            val collection = fs.collection("users").document(userId).collection("projects")

            projects.forEach { proj ->
                val docRef = collection.document(proj.id.toString())
                val data = mapOf(
                    "id" to proj.id,
                    "title" to proj.title,
                    "description" to proj.description,
                    "repositoryUrl" to proj.repositoryUrl,
                    "liveUrl" to proj.liveUrl,
                    "technologies" to proj.technologies,
                    "status" to proj.status,
                    "skillsTargeted" to proj.skillsTargeted,
                    "updatedAt" to System.currentTimeMillis()
                )
                batch.set(docRef, data, SetOptions.merge())
            }
            owner.requireCurrentUid()
            batch.commit().await()
            true
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "Projects sync note: ${e.message}")
            false
        }
    }

    /**
     * Download and merge cloud data from Firestore into local Room database
     */
    private suspend fun downloadAllFromCloud(
        targetDao: CareerDao,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ): Int {
        val userId = owner.requireCurrentUid()
        var downloadCount = 0
        return try {
            // 1. Download Profile
            val profileDoc = fs.collection("users").document(userId)
                .collection("profile").document("current")
                .get()
                .await()

            owner.requireCurrentUid()
            if (profileDoc.exists()) {
                val data = profileDoc.data
                if (data != null) {
                    val localProfile = targetDao.getUserProfile(userId) ?: UserProfile(id = userId)
                    val mergedProfile = localProfile.copy(
                        id = userId,
                        fullName = (data["fullName"] as? String) ?: localProfile.fullName,
                        headline = (data["headline"] as? String) ?: localProfile.headline,
                        email = (data["email"] as? String) ?: localProfile.email,
                        targetRole = (data["targetRole"] as? String) ?: localProfile.targetRole,
                        targetIndustry = (data["targetIndustry"] as? String) ?: localProfile.targetIndustry,
                        targetSalary = (data["targetSalary"] as? String) ?: localProfile.targetSalary,
                        targetCompanyTier = (data["targetCompanyTier"] as? String) ?: localProfile.targetCompanyTier,
                        location = (data["location"] as? String) ?: localProfile.location,
                        bio = (data["bio"] as? String) ?: localProfile.bio,
                        education = (data["education"] as? String) ?: localProfile.education,
                        experienceYears = (data["experienceYears"] as? Number)?.toFloat() ?: localProfile.experienceYears,
                        readinessScore = (data["readinessScore"] as? Number)?.toInt() ?: localProfile.readinessScore
                    )
                    owner.requireCurrentUid()
                    targetDao.insertOrUpdateProfile(mergedProfile)
                    downloadCount++
                }
            }

            // 2. Download Job Applications
            owner.requireCurrentUid()
            val appsSnapshot = fs.collection("users").document(userId)
                .collection("applications")
                .get()
                .await()

            for (doc in appsSnapshot.documents) {
                val d = doc.data ?: continue
                val app = JobApplication(
                    id = (d["id"] as? String) ?: doc.id,
                    userId = userId,
                    company = (d["company"] as? String) ?: "Company",
                    roleTitle = (d["roleTitle"] as? String) ?: "Engineer",
                    location = (d["location"] as? String) ?: "Remote",
                    salaryOffered = (d["salaryOffered"] as? String) ?: "$180k",
                    stage = (d["stage"] as? String) ?: "APPLIED",
                    appliedDate = (d["appliedDate"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                    matchScore = (d["matchScore"] as? Number)?.toInt() ?: 85,
                    notes = (d["notes"] as? String) ?: "",
                    interviewDate = (d["interviewDate"] as? String) ?: ""
                )
                owner.requireCurrentUid()
                targetDao.insertJobApplication(app)
                downloadCount++
            }

            // 3. Download Skills
            owner.requireCurrentUid()
            val skillsSnapshot = fs.collection("users").document(userId)
                .collection("skills")
                .get()
                .await()

            val cloudSkills = mutableListOf<UserSkill>()
            for (doc in skillsSnapshot.documents) {
                val d = doc.data ?: continue
                cloudSkills.add(
                    UserSkill(
                        userId = userId,
                        skillName = (d["skillName"] as? String) ?: doc.id,
                        category = (d["category"] as? String) ?: "Core",
                        proficiencyLevel = (d["proficiencyLevel"] as? Number)?.toInt() ?: 3,
                        verified = (d["verified"] as? Boolean) ?: false,
                        source = (d["source"] as? String) ?: "cloud_firestore"
                    )
                )
            }
            if (cloudSkills.isNotEmpty()) {
                owner.requireCurrentUid()
                targetDao.insertUserSkills(cloudSkills)
                downloadCount += cloudSkills.size
            }

            owner.requireCurrentUid()
            Log.d("FirestoreSync", "Downloaded & merged $downloadCount entities from Firestore.")
            downloadCount
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            Log.w("FirestoreSync", "Cloud download error: ${e.message}")
            0
        }
    }

    /**
     * Trigger full two-way cloud synchronization (Upload local + Download cloud)
     */
    internal suspend fun triggerFullCloudSync(
        profile: UserProfile,
        apps: List<JobApplication>,
        skills: List<UserSkill>,
        projects: List<PortfolioProject> = emptyList(),
        interviews: List<InterviewSession> = emptyList(),
        targetDao: CareerDao? = dao,
        // Default arguments are evaluated before this call switches to the IO dispatcher.
        owner: CloudSyncOwner? = captureCloudSyncOwner()
    ): CloudSyncStatus = withContext(Dispatchers.IO) {
        if (owner == null) {
            return@withContext CloudSyncStatus(
                isSyncing = false,
                lastSyncTimestamp = "Offline Mode",
                itemsSynced = 0,
                itemsDownloaded = 0,
                syncStatus = "Cloud Sync Unavailable: Please authenticate to enable cloud synchronization.",
                isSuccess = false,
                errorMessage = "User not authenticated"
            )
        }

        val fs = getFirestoreSafe()
        if (fs == null) {
            return@withContext CloudSyncStatus(
                isSyncing = false,
                lastSyncTimestamp = "Offline Mode",
                itemsSynced = 0,
                itemsDownloaded = 0,
                syncStatus = "Cloud Sync Not Configured: Firebase credentials not found. Operating safely in local offline database mode.",
                isSuccess = false,
                errorMessage = "Firebase not configured"
            )
        }

        var uploadedCount = 0
        try {
            owner.requireCurrentUid()
            // UI flows may briefly hold the previous account's rows after an auth transition.
            // Never relabel those rows (or local-only rows) as belonging to the current account.
            if (owner.owns(profile.id) && syncProfileToCloud(profile, fs, owner)) uploadedCount++

            apps.filter { owner.owns(it.userId) }.forEach { app ->
                if (syncJobApplicationToCloud(app, fs, owner)) uploadedCount++
            }

            val ownedSkills = skills.filter { owner.owns(it.userId) }
            if (ownedSkills.isNotEmpty() && syncSkillsToCloud(ownedSkills, fs, owner)) {
                uploadedCount += ownedSkills.size
            }

            val ownedProjects = projects.filter { owner.owns(it.userId) }
            if (ownedProjects.isNotEmpty() && syncProjectsToCloud(ownedProjects, fs, owner)) {
                uploadedCount += ownedProjects.size
            }

            interviews.filter { owner.owns(it.userId) }.forEach { interview ->
                if (syncInterviewSessionToCloud(interview, fs, owner)) uploadedCount++
            }

            val downloadedCount = targetDao?.let { downloadAllFromCloud(it, fs, owner) } ?: 0
            owner.requireCurrentUid()
            val timeStr = java.text.SimpleDateFormat("MMM dd, HH:mm:ss", java.util.Locale.US).format(java.util.Date())

            CloudSyncStatus(
                isSyncing = false,
                lastSyncTimestamp = timeStr,
                itemsSynced = uploadedCount,
                itemsDownloaded = downloadedCount,
                syncStatus = "Bi-directional sync complete: $uploadedCount uploaded, $downloadedCount merged from Firestore",
                isSuccess = true
            )
        } catch (e: CloudSyncAccountChangedException) {
            CloudSyncStatus(
                itemsSynced = uploadedCount,
                syncStatus = "Cloud sync stopped because the signed-in account changed. Retry from the active account.",
                isSuccess = false,
                errorMessage = e.message
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val timeStr = java.text.SimpleDateFormat("MMM dd, HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            CloudSyncStatus(
                isSyncing = false,
                lastSyncTimestamp = timeStr,
                itemsSynced = uploadedCount,
                syncStatus = "Cloud Sync Unavailable (${e.localizedMessage ?: "Firebase unreachable"}) - Operating in local offline mode.",
                isSuccess = false,
                errorMessage = e.message
            )
        }
    }
}

