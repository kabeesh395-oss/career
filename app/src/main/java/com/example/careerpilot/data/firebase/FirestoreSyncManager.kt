package com.example.careerpilot.data.firebase

import android.content.Context
import android.util.Log
import com.example.careerpilot.data.local.CareerDao
import com.example.careerpilot.data.model.*
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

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
    ) {
        val userId = owner.requireCurrentUid()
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
            "readinessScore" to profile.readinessScore,
            "updatedAt" to System.currentTimeMillis()
        )
        owner.requireCurrentUid()
        fs.collection("users").document(userId)
            .collection("profile").document("current")
            .set(profileMap, SetOptions.merge())
            .await()
        Log.d("FirestoreSync", "User profile synced to Firestore: $userId")
    }

    /**
     * Sync Job Application to Cloud Firestore
     */
    private suspend fun syncJobApplicationToCloud(
        app: JobApplication,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ) {
        val userId = owner.requireCurrentUid()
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
    }

    /**
     * Sync all user skills to Cloud Firestore
     */
    private suspend fun syncSkillsToCloud(
        skills: List<UserSkill>,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ) {
        val userId = owner.requireCurrentUid()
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
    }

    /**
     * Sync Portfolio Projects to Cloud Firestore
     */
    private suspend fun syncProjectsToCloud(
        projects: List<PortfolioProject>,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner
    ) {
        val userId = owner.requireCurrentUid()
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
    }

    /**
     * Download and merge cloud data from Firestore into local Room database
     */
    private suspend fun downloadAllFromCloud(
        targetDao: CareerDao,
        fs: FirebaseFirestore,
        owner: CloudSyncOwner,
        outcome: CloudSyncOutcome
    ) {
        val userId = owner.requireCurrentUid()
        attempt(outcome, "Profile restore") {
            owner.requireCurrentUid()
            val profileDoc = fs.collection("users").document(userId)
                .collection("profile").document("current")
                .get(Source.SERVER)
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
                        readinessScore = if (data.containsKey("readinessScore"))
                            cloudReadinessScore(data["readinessScore"], localProfile.readinessScore)
                        else localProfile.readinessScore
                    )
                    owner.requireCurrentUid()
                    targetDao.insertOrUpdateProfile(mergedProfile)
                    outcome.downloaded++
                }
            }
        }
        attempt(outcome, "Application restore") {
            owner.requireCurrentUid()
            val appsSnapshot = fs.collection("users").document(userId)
                .collection("applications")
                .get(Source.SERVER)
                .await()

            for (doc in appsSnapshot.documents) {
                val app = doc.data?.let { cloudJobApplication(doc.id, userId, it) }
                if (app == null) {
                    outcome.fail("Invalid application restore")
                    continue
                }
                owner.requireCurrentUid()
                if (targetDao.mergeOwnedCloudJobApplication(app)) {
                    outcome.downloaded++
                } else {
                    outcome.fail("Conflicting application restore")
                }
            }
        }
        attempt(outcome, "Skill restore") {
            owner.requireCurrentUid()
            val skillsSnapshot = fs.collection("users").document(userId)
                .collection("skills")
                .get(Source.SERVER)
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
                // Preserve the account's local edited skills and merge only missing names.
                outcome.downloaded += targetDao.mergeMissingOwnedSkills(userId, cloudSkills)
            }
        }
    }

    private suspend fun attempt(outcome: CloudSyncOutcome, operation: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            if (e is CloudSyncAccountChangedException || e is CancellationException) throw e
            val code = (e as? FirebaseFirestoreException)?.code
            outcome.fail(operation, code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                code == FirebaseFirestoreException.Code.UNAUTHENTICATED)
            Log.w("FirestoreSync", "$operation did not complete")
        }
    }

    /**
     * Upload and restore supported cloud data for the captured owner.
     */
    internal suspend fun triggerFullCloudSync(
        profile: UserProfile,
        apps: List<JobApplication>,
        skills: List<UserSkill>,
        projects: List<PortfolioProject> = emptyList(),
        // Retained for existing callers; sessions are deliberately not sent to cloud.
        @Suppress("UNUSED_PARAMETER") interviews: List<InterviewSession> = emptyList(),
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

        val outcome = CloudSyncOutcome()
        try {
            owner.requireCurrentUid()
            // Flows may still contain rows from the prior owner; the pinned owner filters them.
            if (owner.owns(profile.id)) attempt(outcome, "Profile upload") {
                syncProfileToCloud(profile, fs, owner)
                outcome.uploaded++
            }

            apps.filter { owner.owns(it.userId) }.forEach { app ->
                attempt(outcome, "Application upload") {
                    syncJobApplicationToCloud(app, fs, owner)
                    outcome.uploaded++
                }
            }

            val ownedSkills = skills.filter { owner.owns(it.userId) }
            if (ownedSkills.isNotEmpty()) attempt(outcome, "Skill upload") {
                syncSkillsToCloud(ownedSkills, fs, owner)
                outcome.uploaded += ownedSkills.size
            }

            val ownedProjects = projects.filter { owner.owns(it.userId) }
            if (ownedProjects.isNotEmpty()) attempt(outcome, "Project upload") {
                syncProjectsToCloud(ownedProjects, fs, owner)
                outcome.uploaded += ownedProjects.size
            }

            if (targetDao != null) downloadAllFromCloud(targetDao, fs, owner, outcome)
            owner.requireCurrentUid()
            val timeStr = java.text.SimpleDateFormat("MMM dd, HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            outcome.status(timeStr, restoreAvailable = targetDao != null)
        } catch (e: CloudSyncAccountChangedException) {
            CloudSyncStatus(
                itemsSynced = outcome.uploaded,
                itemsDownloaded = outcome.downloaded,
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
                itemsSynced = outcome.uploaded,
                itemsDownloaded = outcome.downloaded,
                syncStatus = "Cloud sync could not finish. Local data is still available.",
                isSuccess = false,
                errorMessage = "Unexpected cloud sync error"
            )
        }
    }
}

/** A documented null means unassessed; never supply a made-up fallback score. */
internal fun cloudReadinessScore(value: Any?, existingScore: Int?): Int? {
    if (value == null) return null
    val number = value as? Number ?: return existingScore
    val numeric = number.toDouble()
    return if (numeric.isFinite() && numeric in 0.0..100.0 && numeric == number.toInt().toDouble())
        number.toInt() else existingScore
}

/** Restore actual cloud fields; never manufacture application evidence or trust a different document ID. */
internal fun cloudJobApplication(docId: String, ownerUid: String, data: Map<String, Any?>): JobApplication? {
    if (docId.isBlank() || ownerUid.isBlank()) return null
    if (data.containsKey("id") && data["id"] != docId) return null
    val company = (data["company"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val roleTitle = (data["roleTitle"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    val stage = (data["stage"] as? String)?.takeIf {
        it in setOf("WISHLIST", "APPLIED", "SCREENING", "TECHNICAL", "OFFER", "REJECTED")
    } ?: return null

    val numericDate = (data["appliedDate"] as? Number)?.toDouble() ?: return null
    val appliedDate = numericDate.toLong()
    // Epoch milliseconds must be finite, integral, and representable as a calendar date.
    if (!numericDate.isFinite() || numericDate != appliedDate.toDouble() ||
        appliedDate !in 0L..253402300799999L) return null

    val scoreValue = data["matchScore"]
    val matchScore = if (scoreValue == null) 0 else cloudReadinessScore(scoreValue, null) ?: return null

    fun optionalText(key: String): String? = if (data[key] == null) "" else data[key] as? String
    return JobApplication(
        id = docId,
        userId = ownerUid,
        company = company,
        roleTitle = roleTitle,
        stage = stage,
        appliedDate = appliedDate,
        matchScore = matchScore,
        location = optionalText("location") ?: return null,
        salaryOffered = optionalText("salaryOffered") ?: return null,
        notes = optionalText("notes") ?: return null,
        interviewDate = optionalText("interviewDate") ?: return null
    )
}
