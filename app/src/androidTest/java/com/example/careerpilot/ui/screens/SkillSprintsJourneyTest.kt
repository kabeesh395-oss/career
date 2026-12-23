package com.example.careerpilot.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.data.model.SkillGap
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.repository.CareerRepository
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SkillSprintsJourneyTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: CareerRepository
    private val pendingToggle = AtomicReference<Job?>(null)
    private val userId = "skill-sprint-journey-user"
    private val gap = SkillGap(
        id = 42,
        userId = "skill-sprint-journey-user",
        targetRole = "Android Developer",
        skillName = "Kotlin Coroutines",
        category = "Programming",
        requiredLevel = 4,
        currentLevel = 1,
        gapScore = 3,
        priority = "high",
        recommendation = "Practice structured concurrency and cancellation."
    )

    @Before
    fun setUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = database.careerDao()
        repository = CareerRepository(
            dao = dao,
            userIdFlow = flowOf(userId),
            userIdProvider = { userId }
        )
        dao.insertOrUpdateProfile(
            UserProfile(id = userId, fullName = "Sprint Test", targetRole = "Android Developer")
        )
        dao.insertSkillGaps(listOf(gap))
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) {
            database.close()
        }
    }

    private fun awaitToggle() {
        val job = checkNotNull(pendingToggle.getAndSet(null)) { "The milestone click did not invoke its callback" }
        runBlocking { withTimeout(5_000L) { job.join() } }
        check(!job.isCancelled) { "The milestone update was cancelled" }
    }

    private fun assertCompletedMilestone(sprintId: String, index: Int) {
        awaitToggle()
        val saved = runBlocking { database.careerDao().getSkillSprint(sprintId, userId) }
        assertEquals(index + 1, saved?.completedMilestones)
        // A completed Room write does not guarantee that the flow has reached Compose.
        val tag = "sprint_milestone_${sprintId}_${index}"
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasTestTag(tag) and isOn()).fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithTag(tag).assertIsOn()
    }

    @Test
    fun createsSprintFromSavedGapAndPersistsSequentialMilestoneProgress() {
        composeRule.setContent {
            val sprintFlow = remember(database, userId) { database.careerDao().getSkillSprintsFlow(userId) }
            val sprints = sprintFlow.collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()
            MaterialTheme {
                SkillSprintsContent(
                    sprints = sprints.value,
                    activeRoleGaps = listOf(gap),
                    onGenerateSprintFromGap = { gapId ->
                        scope.launch { repository.generateSkillSprintFromGap(gapId) }
                    },
                    onToggleMilestone = { sprintId, index ->
                        pendingToggle.set(scope.launch { repository.toggleSprintMilestone(sprintId, index) })
                    },
                    onClaimSprint = { sprintId ->
                        scope.launch { repository.claimSprintReward(sprintId) }
                    }
                )
            }
        }

        composeRule.onNodeWithTag("generate_sprint_gap_42").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Kotlin Coroutines Practice Sprint").fetchSemanticsNodes().isNotEmpty()
        }

        val sprint = runBlocking { database.careerDao().getSkillSprints(userId).single() }
        assertEquals(userId, sprint.userId)
        assertEquals(42L, sprint.sourceGapId)
        assertEquals("Kotlin Coroutines", sprint.targetSkill)
        composeRule.onNodeWithTag("generate_sprint_gap_42").assertIsNotEnabled()

        composeRule.onNodeWithTag("sprint_milestone_${sprint.id}_0").performScrollTo().assertIsOff().performClick()
        assertCompletedMilestone(sprint.id, 0)

        // A later milestone cannot be skipped; progress must be sequential.
        composeRule.onNodeWithTag("sprint_milestone_${sprint.id}_2").assertIsOff().performScrollTo().performClick()
        awaitToggle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sprint_milestone_${sprint.id}_2").assertIsOff()
        assertEquals(1, runBlocking { database.careerDao().getSkillSprint(sprint.id, userId)?.completedMilestones })

        composeRule.onNodeWithTag("sprint_milestone_${sprint.id}_1").performScrollTo().performClick()
        assertCompletedMilestone(sprint.id, 1)
    }
}
