package com.example.careerpilot.ui.screens

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.data.model.InterviewSession
import com.example.careerpilot.data.repository.CareerRepository
import java.util.UUID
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

    private fun repository(database: AppDatabase) =
        CareerRepository(dao = database.careerDao(), userIdProvider = { owner })
}
