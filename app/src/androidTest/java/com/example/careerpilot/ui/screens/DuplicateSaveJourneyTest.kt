package com.example.careerpilot.ui.screens

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.data.model.JobApplication
import com.example.careerpilot.data.model.InterviewSession
import com.example.careerpilot.data.repository.CareerRepository
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DuplicateSaveJourneyTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val user = "duplicate-save-fixture"

    @Test
    fun replayedInterviewAnswerIsOneSavedRowAfterReopenAndOtherSessionsRemainIndependent() = runBlocking {
        val file = "duplicate-interview-${UUID.randomUUID()}.db"
        val answer = "I add idempotency keys and verify duplicate-event metrics."
        val currentSession: String
        val otherSession: String
        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val repo = repository(db)
                currentSession = repo.startInterviewSession("QA Android Engineer", "Junior").id
                otherSession = repo.startInterviewSession("QA Android Engineer", "Junior").id
                List(2) { async { repo.submitInterviewAnswer(currentSession, 0, answer) } }.awaitAll()
                repo.submitInterviewAnswer(otherSession, 0, answer)
            } finally {
                db.close()
            }

            val reopened = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val dao = reopened.careerDao()
                assertEquals(listOf(answer), dao.getInterviewAnswers(currentSession, user).map { it.answerText })
                assertEquals(1, dao.getInterviewSession(currentSession, user)?.completedQuestions)
                assertEquals(listOf(answer), dao.getInterviewAnswers(otherSession, user).map { it.answerText })
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
        Unit
    }

    @Test
    fun replayedJobDraftDoesNotOverwriteSavedStateOrDuplicateActivity() = runBlocking {
        val file = "duplicate-job-${UUID.randomUUID()}.db"
        val draft = JobApplication(
            id = "qa-original-draft",
            userId = user,
            company = "QA Example Organization",
            roleTitle = "Android Engineer",
            stage = "APPLIED",
            location = "Synthetic city",
            salaryOffered = "",
            notes = "QA-only record",
            interviewDate = ""
        )
        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val repo = repository(db)
                assertTrue(repo.addJobApplication(draft))
                // The tracker edits the owner-tagged row it reads from the current workspace.
                val persisted = db.careerDao().getJobApplications(user).single()
                assertTrue(repo.updateJobApplicationStage(persisted, "SCREENING"))
                List(2) { async { repo.addJobApplication(draft) } }.awaitAll()
                    .forEach { assertFalse(it) }
                assertTrue(repo.addJobApplication(draft.copy(id = "qa-intentional-second-draft")))
            } finally {
                db.close()
            }

            val reopened = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val dao = reopened.careerDao()
                val rows = dao.getJobApplications(user).associateBy { it.id }
                assertEquals(setOf("qa-original-draft", "qa-intentional-second-draft"), rows.keys)
                assertEquals("SCREENING", rows.getValue("qa-original-draft").stage)
                assertEquals("APPLIED", rows.getValue("qa-intentional-second-draft").stage)
                assertEquals(2, dao.getRecentAnalyticsFlow(user).first().count { it.eventName == "Job Application Added" })
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
        Unit
    }

    @Test
    fun replayedConversationRoundCreatesOneSessionAndDoesNotBlockTheNextRound() = runBlocking {
        val file = "duplicate-conversation-${UUID.randomUUID()}.db"
        val session = InterviewSession(
            id = "qa-conversation",
            userId = user,
            roleTarget = "QA Android Engineer",
            difficulty = "Junior"
        )
        val identicalAnswer = "I record queue latency and retry on timeouts."
        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val repo = repository(db)
                List(2) {
                    async { repo.processInterviewProbingTurn(session, 1, "Initial prompt", identicalAnswer, false) }
                }.awaitAll()
                repo.processInterviewProbingTurn(session, 2, "A distinct prompt", identicalAnswer, true)
            } finally {
                db.close()
            }

            val reopened = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val dao = reopened.careerDao()
                assertEquals(listOf(session.id), dao.getInterviews(user).map { it.id })
                assertEquals(listOf(1, 2), dao.getInterviewAnswers(session.id, user).map { it.questionNumber })
                assertEquals(2, dao.getInterviewSession(session.id, user)?.completedQuestions)
                assertEquals("completed", dao.getInterviewSession(session.id, user)?.status)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
        Unit
    }

    @Test
    fun aDraftBoundToOneOwnerCannotBeReplayedIntoAnotherAccount() = runBlocking {
        val file = "job-owner-boundary-${UUID.randomUUID()}.db"
        val draft = JobApplication(
            id = "qa-bound-owner-a",
            userId = "qa-owner-a",
            company = "QA Owner A Company",
            roleTitle = "QA Android Engineer",
            stage = "APPLIED",
            location = "",
            salaryOffered = "",
            notes = "Synthetic private owner A notes",
            interviewDate = ""
        )
        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            try {
                val activeOwner = java.util.concurrent.atomic.AtomicReference("qa-owner-a")
                val dao = db.careerDao()
                val repo = CareerRepository(dao = dao, userIdProvider = { activeOwner.get() })
                repo.addJobApplication(draft)
                activeOwner.set("qa-owner-b")
                val replay = runCatching { repo.addJobApplication(draft) }
                val staleFirstSave = runCatching {
                    repo.addJobApplication(draft.copy(id = "qa-owner-a-not-yet-committed"))
                }
                org.junit.Assert.assertTrue("An owner A replay must be rejected under owner B", replay.isFailure)
                org.junit.Assert.assertTrue("An unsaved owner A draft must not write to owner B", staleFirstSave.isFailure)
                assertEquals(listOf(draft.id), dao.getJobApplications("qa-owner-a").map { it.id })
                assertEquals(emptyList<JobApplication>(), dao.getJobApplications("qa-owner-b"))

                val owned = draft.copy(id = "qa-bound-owner-b", userId = "qa-owner-b", notes = "Owner B synthetic notes")
                repo.addJobApplication(owned)
                assertEquals(listOf(owned.id), dao.getJobApplications("qa-owner-b").map { it.id })
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(file)
        }
        Unit
    }

    private fun repository(db: AppDatabase) = CareerRepository(
        dao = db.careerDao(),
        userIdFlow = flowOf(user),
        userIdProvider = { user }
    )
}
