package com.example.careerpilot.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.data.model.AuditIssue
import com.example.careerpilot.data.model.InterviewAnswer
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.repository.CareerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AuditOwnerIsolationTest {
    @Test
    fun sameRuleDoesNotReplaceAnotherOwnersDecision() = runBlocking<Unit> {
        val db = newInMemoryDatabase()
        try {
            val dao = db.careerDao()
            dao.insertAuditIssue(issue("legacy_user", "RESOLVED"))
            dao.insertAuditIssue(issue("owner-two", "OPEN"))

            assertEquals("RESOLVED", dao.getAuditIssue(RULE, "legacy_user")?.status)
            assertEquals("OPEN", dao.getAuditIssue(RULE, "owner-two")?.status)
            dao.clearAuditIssues("owner-two")
            assertEquals("RESOLVED", dao.getAuditIssue(RULE, "legacy_user")?.status)
        } finally {
            db.close()
        }
    }

    @Test
    fun offlineRefreshAndStatusWriteUseTheSameOwnerAsTheAuditList() = runBlocking<Unit> {
        val db = newInMemoryDatabase()
        try {
            val dao = db.careerDao()
            val currentUser = MutableStateFlow<String?>(null)
            val repository = CareerRepository(dao, currentUser, { currentUser.value }, offlineCareerOwner = OFFLINE)
            dao.insertAuditIssue(issue("legacy_user", "RESOLVED"))

            repository.recalibrateAudit()
            val offline = repository.auditIssuesFlow.first()
            assertTrue(offline.isNotEmpty())
            assertTrue(offline.all { it.userId == OFFLINE })
            assertEquals("OPEN", offline.first { it.id == RULE }.status)
            assertTrue(repository.updateAuditIssueStatus(RULE, "IN_PROGRESS", OFFLINE))
            assertEquals("IN_PROGRESS", dao.getAuditIssue(RULE, OFFLINE)?.status)
            assertEquals("RESOLVED", dao.getAuditIssue(RULE, "legacy_user")?.status)

            currentUser.value = "owner-two"
            repository.recalibrateAudit()
            assertEquals("OPEN", dao.getAuditIssue(RULE, "owner-two")?.status)
            assertFalse(repository.updateAuditIssueStatus(RULE, "RESOLVED", OFFLINE))
            assertEquals("OPEN", dao.getAuditIssue(RULE, "owner-two")?.status)
            assertEquals("IN_PROGRESS", dao.getAuditIssue(RULE, OFFLINE)?.status)
        } finally {
            db.close()
        }
    }

    @Test
    fun signedOutCloudAuditNeverReadsOrRebuildsLegacyRows() = runBlocking<Unit> {
        val db = newInMemoryDatabase()
        try {
            val dao = db.careerDao()
            val repository = CareerRepository(dao)
            val existing = issue("legacy_user", "RESOLVED")
            dao.insertAuditIssue(existing)

            assertTrue(repository.auditIssuesFlow.first().isEmpty())
            assertNull(repository.recalibrateAudit().netAuditScore)
            assertFalse(repository.updateAuditIssueStatus(RULE, "OPEN", "legacy_user"))
            assertEquals(existing, dao.getAuditIssue(RULE, "legacy_user"))
        } finally {
            db.close()
        }
    }

    @Test
    fun failedRecalibrationRetainsExistingIssues() = runBlocking<Unit> {
        val db = newInMemoryDatabase()
        try {
            val dao = db.careerDao()
            val repository = CareerRepository(dao, offlineCareerOwner = OFFLINE)
            val before = issue(OFFLINE, "RESOLVED")
            dao.insertAuditIssue(before)
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER reject_audit_update BEFORE INSERT ON audit_issues
                BEGIN SELECT RAISE(ABORT, 'synthetic audit write failure'); END
            """.trimIndent())

            assertTrue(runCatching { repository.recalibrateAudit() }.isFailure)
            assertEquals(listOf(before), dao.getAuditIssues(OFFLINE))
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationPreservesDecisionsAndPriorAnswersWithoutMixingOwners() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "audit-migration-${UUID.randomUUID()}.db"
        val original = issue("legacy_user", "RESOLVED")
        val answer = InterviewAnswer(
            userId = "legacy_user",
            interviewId = "synthetic-interview",
            questionNumber = 1,
            questionText = "What happened?",
            category = "behavioral",
            difficulty = "standard",
            rubric = "",
            answerText = "A retained answer.",
            score = 50,
            clarityScore = 50,
            technicalScore = 50,
            feedback = "Retained feedback.",
            suggestedImprovement = ""
        )
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                fixture.careerDao().insertAuditIssue(original)
                fixture.careerDao().insertInterviewAnswer(answer)
                val sql = fixture.openHelper.writableDatabase
                // Reconstruct the old table shape on a standalone synthetic fixture.
                // All unaffected tables are identical in schema versions 7 and 8.
                recreateV7Table(sql, "audit_issues", emptySet())
                recreateV7Table(sql, "interview_answers", setOf("conversationReply", "conversationReplyIsQuestion"))
                sql.version = 7
            } finally {
                fixture.close()
            }

            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_7_8).build()
            try {
                val dao = migrated.careerDao()
                val oldAnswer = dao.getAllInterviewAnswers("legacy_user").single()
                assertEquals(answer.answerText, oldAnswer.answerText)
                assertNull(oldAnswer.conversationReply)
                assertNull(oldAnswer.conversationReplyIsQuestion)
                assertEquals(original, dao.getAuditIssue(RULE, "legacy_user"))
                dao.insertAuditIssue(issue(OFFLINE, "OPEN"))
                assertEquals(original, dao.getAuditIssue(RULE, "legacy_user"))
                assertEquals("OPEN", dao.getAuditIssue(RULE, OFFLINE)?.status)
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun recreateV7Table(sql: SupportSQLiteDatabase, table: String, excluded: Set<String>) {
        val names = mutableListOf<String>()
        val declarations = mutableListOf<String>()
        sql.query("PRAGMA table_info($table)").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                if (name in excluded) continue
                val type = cursor.getString(2)
                val notNull = if (cursor.getInt(3) == 1) " NOT NULL" else ""
                val default = if (cursor.isNull(4)) "" else " DEFAULT ${cursor.getString(4)}"
                val primaryKey = if (name == "id") {
                    if (table == "interview_answers") " PRIMARY KEY AUTOINCREMENT" else " PRIMARY KEY"
                } else ""
                names += name
                declarations += "`$name` $type$notNull$default$primaryKey"
            }
        }
        val columns = names.joinToString(",") { "`$it`" }
        sql.beginTransaction()
        try {
            sql.execSQL("CREATE TABLE ${table}_v7 (${declarations.joinToString(",")})")
            sql.execSQL("INSERT INTO ${table}_v7 ($columns) SELECT $columns FROM $table")
            sql.execSQL("DROP TABLE $table")
            sql.execSQL("ALTER TABLE ${table}_v7 RENAME TO $table")
            sql.setTransactionSuccessful()
        } finally {
            sql.endTransaction()
        }
    }

    @Test
    fun unsupportedVersionFailsClosedAndPreservesDatabaseRows() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "audit-unsupported-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
                legacy.execSQL("CREATE TABLE synthetic_marker (value TEXT NOT NULL)")
                legacy.execSQL("INSERT INTO synthetic_marker VALUES ('preserve me')")
                legacy.version = 4
            }
            val unsupported = AppDatabase.openDatabase(context, name)
            try {
                val failure = runCatching { unsupported.openHelper.writableDatabase }.exceptionOrNull()
                assertTrue(failure is IllegalStateException)
                assertTrue(failure?.message.orEmpty().contains("migration from 4 to 8", ignoreCase = true))
            } finally {
                unsupported.close()
            }
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { legacy ->
                assertEquals(4, legacy.version)
                legacy.rawQuery("SELECT value FROM synthetic_marker", null).use {
                    assertTrue(it.moveToFirst())
                    assertEquals("preserve me", it.getString(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun newOfflineResumeAndRecommendationsUseOnlyDeviceEvidence() = runBlocking<Unit> {
        val db = newInMemoryDatabase()
        try {
            val dao = db.careerDao()
            val repository = CareerRepository(dao, offlineCareerOwner = OFFLINE)
            dao.insertOrUpdateProfile(UserProfile(id = OFFLINE, targetRole = "Offline role"))
            dao.insertOrUpdateProfile(UserProfile(id = "legacy_user", targetRole = "Legacy role"))
            val legacy = issue("legacy_user", "RESOLVED")
            dao.insertAuditIssue(legacy)

            val saved = repository.analyzeResumeText("I implemented Kotlin architecture.", "synthetic.pdf")
            assertEquals(OFFLINE, saved.userId)
            assertEquals("synthetic.pdf", repository.latestResumeAuditFlow.first()?.filename)
            assertNull(dao.getLatestResumeAudit("legacy_user"))
            assertNull(dao.getAuditIssue("audit_res_missing", OFFLINE))
            assertEquals(legacy, dao.getAuditIssue(RULE, "legacy_user"))
            assertTrue(repository.getNextBestAction().whyItMatters.contains("Offline role"))
        } finally {
            db.close()
        }
    }

    private fun newInMemoryDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).build()

    private fun issue(owner: String, status: String) = AuditIssue(
        id = RULE,
        userId = owner,
        ruleId = "RULE_PROD_DEPLOYMENT",
        category = "Production Evidence",
        title = "Synthetic",
        severity = "HIGH",
        scoreImpact = 0,
        evidence = "",
        explanation = "",
        recommendedFix = "",
        estimatedEffort = "",
        verificationRequirement = "",
        status = status
    )

    companion object {
        private const val RULE = "audit_prod_deployment"
        private const val OFFLINE = "test-offline-owner"
    }
}
