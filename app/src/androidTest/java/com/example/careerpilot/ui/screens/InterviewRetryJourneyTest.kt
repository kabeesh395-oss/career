package com.example.careerpilot.ui.screens

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.data.model.InterviewAnswer
import com.example.careerpilot.data.model.InterviewSession
import com.example.careerpilot.data.repository.CareerRepository
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InterviewRetryJourneyTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val owner = "interview-retry-fixture"

    @Test
    fun reopenReplaysOriginalQuestionAndFinalReplyWithoutAddingNewRounds() = runBlocking {
        val file = "interview-retry-${UUID.randomUUID()}.db"
        val session = InterviewSession(
            id = "qa-preserve-follow-up",
            userId = owner,
            roleTarget = "QA Android Engineer",
            difficulty = "Junior"
        )
        val question = "Describe a safe retry strategy."
        val answer = "I verify prior work before retrying and record its outcome."
        try {
            val original = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            val (firstReply, firstScore) = try {
                repository(original).processInterviewProbingTurn(session, 1, question, answer, false)
            } finally {
                original.close()
            }
            assertTrue(firstReply.isProbingQuestion)
            val reopened = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val repo = repository(reopened)
                val (retry, retryScore) =
                    repo.processInterviewProbingTurn(session, 1, question, "This must not replace the original.", false)
                assertEquals(firstReply.content, retry.content)
                assertEquals(firstReply.feedbackSnippet, retry.feedbackSnippet)
                assertTrue(retry.isProbingQuestion)
                assertEquals(firstScore, retryScore)
                val (finalReply, finalScore) =
                    repo.processInterviewProbingTurn(session, 2, retry.content, answer, true)
                assertFalse(finalReply.isProbingQuestion)
                val (finalRetry, finalRetryScore) =
                    repo.processInterviewProbingTurn(session, 2, retry.content, answer, true)
                assertEquals(finalReply.content, finalRetry.content)
                assertFalse(finalRetry.isProbingQuestion)
                assertEquals(finalScore, finalRetryScore)

                val rejected = runCatching {
                    repo.processInterviewProbingTurn(session, 3, "This is not a prompt.", "Do not save.", true)
                }
                assertTrue("A completed interview must reject a third answer", rejected.exceptionOrNull() is IllegalStateException)
                val dao = reopened.careerDao()
                assertEquals(listOf(answer, answer), dao.getInterviewAnswers(session.id, owner).map { it.answerText })
                assertEquals("completed", dao.getInterviewSession(session.id, owner)?.status)
                assertEquals(2, dao.getInterviewSession(session.id, owner)?.completedQuestions)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
    }

    @Test
    fun failedAuditRollsBackNewAnswerAndSafeRetryWritesOnce() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = repository(db)
            val dao = db.careerDao()
            val session = InterviewSession(
                id = "qa-audit-retry",
                userId = owner,
                roleTarget = "QA Android Engineer",
                difficulty = "Junior"
            )
            val answer = "Retain this response for retry."
            db.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER qa_fail_audit BEFORE INSERT ON analytics_events
                WHEN NEW.eventName = 'Audit Recalibrated'
                BEGIN SELECT RAISE(ABORT, 'qa audit write failed'); END
                """.trimIndent()
            )
            val failure = runCatching {
                repo.processInterviewProbingTurn(session, 1, "Prompt", answer, false)
            }
            assertTrue("The forced audit write should fail the answer transaction", failure.isFailure)
            assertEquals(emptyList<String>(), dao.getInterviewAnswers(session.id, owner).map { it.answerText })
            assertEquals(null, dao.getInterviewSession(session.id, owner))

            db.openHelper.writableDatabase.execSQL("DROP TRIGGER qa_fail_audit")
            val firstReply = repo.processInterviewProbingTurn(session, 1, "Prompt", answer, false)
            val retry = repo.processInterviewProbingTurn(session, 1, "Prompt", answer, false)
            assertEquals(firstReply, retry)
            assertEquals(listOf(answer), dao.getInterviewAnswers(session.id, owner).map { it.answerText })
            assertEquals(1, dao.getRecentAnalyticsFlow(owner).first().count { it.eventName == "Audit Recalibrated" })
        } finally {
            db.close()
        }
    }

    @Test
    fun legacyAnswerWithoutReplyRecoversAnOfflinePrompt() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val session = InterviewSession(
                id = "qa-legacy-answer",
                userId = owner,
                roleTarget = "QA Android Engineer",
                difficulty = "Junior"
            )
            val dao = db.careerDao()
            dao.saveInterviewAnswerOnce(
                InterviewAnswer(
                    userId = owner,
                    interviewId = session.id,
                    questionNumber = 1,
                    questionText = "Legacy fixture",
                    category = "Conversational Probing",
                    difficulty = "Junior",
                    rubric = "Legacy fixture",
                    answerText = "Already stored.",
                    score = 42,
                    clarityScore = 0,
                    technicalScore = 0,
                    feedback = "Old saved feedback",
                    suggestedImprovement = ""
                ),
                session,
                false
            )
            val (reply, score) = repository(db).processInterviewProbingTurn(
                session, 1, "Legacy fixture", "Ignored on replay.", false
            )
            assertTrue(reply.isProbingQuestion)
            assertTrue(reply.content.startsWith("The original reply wasn't stored."))
            assertEquals("Old saved feedback", reply.feedbackSnippet)
            assertEquals(42, score)
            assertEquals(1, dao.getInterviewAnswers(session.id, owner).size)
        } finally {
            db.close()
        }
    }

    private fun repository(database: AppDatabase) =
        CareerRepository(dao = database.careerDao(), userIdProvider = { owner })
}
