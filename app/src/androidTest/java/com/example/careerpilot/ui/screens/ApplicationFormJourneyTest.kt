package com.example.careerpilot.ui.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.MainActivity
import com.example.careerpilot.data.local.AppDatabase
import com.example.careerpilot.ui.viewmodel.CareerViewModel
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApplicationFormJourneyTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun twoSaveActionsKeepOneJobVisibleAfterActivityRecreation() {
        val owner = syntheticFixtureOwner()
        val company = "QA Company ${UUID.randomUUID().toString().take(8)}"
        val dao = AppDatabase.getDatabase(compose.activity.applicationContext).careerDao()
        fun savedRows() = runBlocking {
            dao.getJobApplications(owner).filter { it.company == company }
        }
        try {
            openApplicationTracker()
            compose.onNodeWithTag("add_application_button").performClick()
            compose.onNodeWithTag("application_company_input").performTextInput(company)
            compose.onNodeWithTag("application_role_input").performTextInput("QA Android Engineer")
            // Trigger Save through the modal's live semantics; do not wait for the Activity
            // root to regain focus while the Compose Dialog is correctly in front.
            val saveAction = checkNotNull(
                compose.onNodeWithTag("application_save_button")
                    .fetchSemanticsNode().config[SemanticsActions.OnClick].action
            )
            // Replay the same live accessibility action twice before Compose can recompose.
            compose.runOnIdle {
                saveAction.invoke()
                saveAction.invoke()
            }
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithTag("application_save_button").fetchSemanticsNodes().isEmpty()
            }
            assertEquals(1, savedRows().size)

            compose.activityRule.scenario.recreate()
            awaitAppNavigation()
            if (compose.onAllNodesWithTag("application_tracker").fetchSemanticsNodes().isEmpty()) {
                openApplicationTracker()
            }
            compose.onNodeWithTag("application_tracker").performScrollToNode(hasText(company))
            compose.onNodeWithText(company).assertIsDisplayed()
            assertEquals(1, savedRows().size)
        } finally {
            val rows = savedRows()
            runBlocking { rows.forEach { dao.deleteJobApplication(it) } }
        }
    }

    @Test
    fun canceledDraftDoesNotPreFillTheNextNewApplication() {
        syntheticFixtureOwner()
        val company = "QA abandoned ${UUID.randomUUID().toString().take(8)}"

        openApplicationTracker()
        compose.onNodeWithTag("add_application_button").performClick()
        compose.onNodeWithTag("application_company_input").performTextInput(company)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("add_application_button").performClick()

        compose.onNodeWithText(company).assertDoesNotExist()
    }

    @Test
    fun unavailableReminderIsInformationalAndNotClickable() {
        val owner = syntheticFixtureOwner()
        val company = "QA reminder " + UUID.randomUUID().toString().take(8)
        val dao = AppDatabase.getDatabase(compose.activity.applicationContext).careerDao()
        fun rows() = runBlocking {
            dao.getJobApplications(owner).filter { it.company == company }
        }
        try {
            openApplicationTracker()
            compose.onNodeWithTag("add_application_button").performClick()
            compose.onNodeWithTag("application_company_input").performTextInput(company)
            compose.onNodeWithTag("application_role_input").performTextInput("QA Android Engineer")
            val save = checkNotNull(
                compose.onNodeWithTag("application_save_button")
                    .fetchSemanticsNode().config[SemanticsActions.OnClick].action
            )
            compose.runOnIdle { save.invoke() }
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithTag("application_save_button").fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithTag("application_tracker").performScrollToNode(hasText(company))
            compose.onNodeWithTag("reminder_unavailable")
                .assertIsDisplayed()
                .assertHasNoClickAction()
        } finally {
            runBlocking { rows().forEach { dao.deleteJobApplication(it) } }
        }
    }

    @Test
    fun realPendingSaveSurvivesRecreationAndRejectsInterveningEdits() {
        val owner = syntheticFixtureOwner()
        val company = "QA pending ${UUID.randomUUID().toString().take(8)}"
        val db = AppDatabase.getDatabase(compose.activity.applicationContext)
        val dao = db.careerDao()
        fun rows() = runBlocking {
            dao.getJobApplications(owner).filter { it.company == company }
        }
        val transactionStarted = CountDownLatch(1)
        val releaseTransaction = CountDownLatch(1)
        val barrier = Thread {
            db.runInTransaction {
                transactionStarted.countDown()
                check(releaseTransaction.await(30, TimeUnit.SECONDS)) { "Test did not release its Room barrier" }
            }
        }
        try {
            openApplicationTracker()
            compose.onNodeWithTag("add_application_button").performClick()
            compose.onNodeWithTag("application_company_input").performTextInput(company)
            compose.onNodeWithTag("application_role_input").performTextInput("QA Android Engineer")
            val save = checkNotNull(
                compose.onNodeWithTag("application_save_button")
                    .fetchSemanticsNode().config[SemanticsActions.OnClick].action
            )

            barrier.start()
            check(transactionStarted.await(5, TimeUnit.SECONDS)) { "Could not enter the test Room barrier" }
            compose.runOnIdle { save.invoke() }
            compose.activityRule.scenario.recreate()
            awaitAppNavigation()
            if (compose.onAllNodesWithTag("application_tracker").fetchSemanticsNodes().isEmpty()) {
                openApplicationTracker()
            }
            compose.onNodeWithTag("application_company_input").assertIsNotEnabled()
            compose.onNodeWithTag("application_role_input").assertIsNotEnabled()
            compose.onNodeWithTag("application_save_button").assertIsNotEnabled()

            releaseTransaction.countDown()
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithTag("application_save_button").fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithTag("application_tracker").performScrollToNode(hasText(company))
            compose.onNodeWithText(company).assertIsDisplayed()
            assertEquals(1, rows().size)
        } finally {
            releaseTransaction.countDown()
            barrier.join(5_000)
            val owned = rows()
            runBlocking { owned.forEach { dao.deleteJobApplication(it) } }
        }
    }

    private fun syntheticFixtureOwner(): String = compose.runOnIdle {
        val model = ViewModelProvider(compose.activity)[CareerViewModel::class.java]
        assumeFalse("This synthetic offline journey must not write into a Firebase account.", model.isFirebaseConfigured())
        checkNotNull(model.currentApplicationDraftOwner())
    }

    private fun awaitAppNavigation() {
        // MainActivity shows a real delayed splash on every launch/recreation.
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithTag("nav_hub", useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1
        }
    }

    private fun openApplicationTracker() {
        awaitAppNavigation()
        compose.onNodeWithTag("nav_hub", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("career_hub_modules").performScrollToNode(hasTestTag("hub_item_applications"))
        compose.onNodeWithTag("hub_item_applications").performClick()
    }
}
