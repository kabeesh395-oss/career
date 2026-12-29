package com.example.careerpilot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.unit.dp
import java.util.UUID
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.MainActivity
import com.example.careerpilot.data.remote.freeai.OpenRouterFreeClient
import com.example.careerpilot.ui.viewmodel.CareerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerSafeControlsJourneyTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun awaitOfflineHome() {
        compose.runOnIdle {
            val model = ViewModelProvider(compose.activity)[CareerViewModel::class.java]
            assumeFalse("No configured cloud account or provider may be used.", model.isFirebaseConfigured())
        }
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithTag("nav_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun unavailablePasswordAndDeletionControlsAreInformationalNotFakeOperations() {
        awaitOfflineHome()
        compose.onNodeWithTag("topbar_profile_btn").performClick()
        compose.onNodeWithTag("career_login_local").performScrollTo().performClick()
        compose.onNodeWithTag("profile_screen_list").performScrollToNode(hasTestTag("change_password_item"))
        compose.onNodeWithTag("change_password_item").performClick()
        compose.onNodeWithText("This profile has no email password. Use Forgot password on the email sign-in screen for a cloud account.").assertExists()
        compose.onNodeWithText("Current Password").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("profile_screen_list").performScrollToNode(hasTestTag("delete_account_item"))
        compose.onNodeWithTag("delete_account_item").performClick()
        compose.onNodeWithText("Account deletion unavailable").assertExists()
        compose.onNodeWithText("Delete Account").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithTag("profile_screen_list").assertExists()
    }

    @Test
    fun twoSavedAnswersFinishPracticeAndShowFullProgressInHistory() {
        awaitOfflineHome()
        assumeFalse("Keep this journey offline.", OpenRouterFreeClient.hasValidApiKey())
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[CareerViewModel::class.java] }
        compose.onNodeWithTag("nav_interview").performClick()
        val list = compose.onNodeWithTag("interview_screen_list")
        list.performScrollToNode(hasTestTag("start_interview_button"))
        compose.onNodeWithTag("start_interview_button").performClick()
        val session = compose.runOnIdle { checkNotNull(model.activeInterviewSession.value) }
        assertEquals(2, session.totalQuestions)

        fun submit(text: String, count: Int) {
            list.performScrollToNode(hasTestTag("interview_answer_input"))
            compose.onNodeWithTag("interview_answer_input").performClick().performTextInput(text)
            Espresso.closeSoftKeyboard()
            list.performScrollToNode(hasTestTag("submit_answer_button"))
            compose.onNodeWithTag("submit_answer_button").performClick()
            compose.waitUntil(timeoutMillis = 15_000) {
                !model.isAnalyzing.value && model.interviews.value.any {
                    it.id == session.id && it.completedQuestions == count && it.totalQuestions == 2
                }
            }
        }
        submit("I use a distributed database.", 1)
        val topic = "Practice topic: Database Performance & Scale"
        list.performScrollToNode(hasText(topic, substring = true))
        compose.onNodeWithText(topic, substring = true).assertIsDisplayed()
        assertEquals("in_progress", model.interviews.value.single { it.id == session.id }.status)
        submit("The clock is slow.", 2)
        val feedback = "It detected 0 listed technical terms"
        list.performScrollToNode(hasText(feedback, substring = true))
        compose.onNodeWithText(feedback, substring = true).assertIsDisplayed()
        assertEquals("completed", model.interviews.value.single { it.id == session.id }.status)
        list.performScrollToNode(hasTestTag("end_interview_button"))
        compose.onNodeWithText("Complete").assertIsDisplayed()
        compose.onNodeWithTag("end_interview_button").assertTextContains("Done").performClick()
        val progressTag = "interview_progress_${session.id}"
        list.performScrollToNode(hasTestTag(progressTag))
        compose.onNodeWithTag(progressTag).assertIsDisplayed().assertTextContains("2/2 Questions", substring = true)
    }

    @Test
    fun applicationReminderExplainsThatNoPushWasScheduled() {
        awaitOfflineHome()
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[CareerViewModel::class.java] }
        compose.onNodeWithTag("nav_hub").performClick()
        compose.onNodeWithTag("career_hub_modules").performScrollToNode(hasTestTag("hub_item_applications"))
        compose.onNodeWithTag("hub_item_applications").performClick()
        compose.onNodeWithTag("add_application_button").performClick()
        compose.onNodeWithTag("application_company_input").performClick().performTextInput("QA Company")
        compose.onNodeWithTag("application_role_input").performClick().performTextInput("QA Engineer")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag("application_save_button").performClick()
        compose.waitUntil(15_000) {
            model.jobApplications.value.any { it.company == "QA Company" && it.roleTitle == "QA Engineer" }
        }
        val application = model.jobApplications.value.single { it.company == "QA Company" && it.roleTitle == "QA Engineer" }
        compose.onNodeWithTag("application_tracker").performScrollToNode(hasText("Reminder unavailable"))
        compose.onNodeWithText("Reminder unavailable").performClick()
        compose.waitUntil(5_000) {
            model.userMessage.value == "No notification was scheduled. Add this interview to your phone calendar for a reminder."
        }
        compose.onNodeWithText("No notification was scheduled. Add this interview to your phone calendar for a reminder.").assertExists()
        check(model.userMessage.value?.contains("scheduled", ignoreCase = true) == true)
        check(application.userId == model.currentApplicationDraftOwner())
    }

    @Test
    fun customOpportunityPersistsNotesAndStatusInTheDeviceWorkspace() {
        awaitOfflineHome()
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[CareerViewModel::class.java] }
        val title = "QA workshop " + UUID.randomUUID().toString().take(8)
        val notes = "Prepare project slides by Friday."
        compose.onNodeWithTag("nav_hub").performClick()
        compose.onNodeWithTag("career_hub_modules").performScrollToNode(hasTestTag("hub_item_opportunities"))
        compose.onNodeWithTag("hub_item_opportunities").performClick()
        compose.onNodeWithTag("add_custom_opportunity_fab").performClick()
        val form = compose.onNodeWithTag("opportunity_add_list")
        fun enter(tag: String, text: String) {
            form.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick().performTextInput(text)
            Espresso.closeSoftKeyboard()
        }
        enter("opportunity_add_title", title)
        enter("opportunity_add_provider", "QA organizer")
        enter("opportunity_add_url", "https://example.org")
        form.performScrollToNode(hasTestTag("opportunity_add_save"))
        compose.onNodeWithTag("opportunity_add_save").assertHeightIsAtLeast(48.dp).performClick()
        compose.waitUntil(15_000) {
            val selected = model.selectedOpportunity.value
            selected != null && selected.title == title && model.opportunities.value.any { it.id == selected.id }
        }
        val saved = checkNotNull(model.selectedOpportunity.value)
        check(saved.id.startsWith("opportunity_"))
        check(saved.userId != "legacy_user")
        val detail = compose.onNodeWithTag("opportunity_detail_list")
        detail.performScrollToNode(hasTestTag("opportunity_status_EXPLORING"))
        compose.onNodeWithTag("opportunity_status_EXPLORING").performClick()
        compose.waitUntil(15_000) { model.selectedOpportunity.value?.status == "EXPLORING" }
        detail.performScrollToNode(hasTestTag("opportunity_deadline_flag"))
        compose.onNodeWithTag("opportunity_deadline_flag").performClick()
        compose.waitUntil(15_000) { model.selectedOpportunity.value?.reminderSet == true }
        detail.performScrollToNode(hasTestTag("opportunity_notes_input"))
        compose.onNodeWithTag("opportunity_notes_input").performScrollTo().performClick().performTextInput(notes)
        Espresso.closeSoftKeyboard()
        detail.performScrollToNode(hasTestTag("opportunity_save_notes"))
        compose.onNodeWithTag("opportunity_save_notes").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.waitUntil(15_000) {
            model.selectedOpportunity.value?.userNotes == notes &&
                model.opportunities.value.any { it.id == saved.id && it.userNotes == notes && it.status == "EXPLORING" && it.reminderSet }
        }
        Espresso.pressBack()
        compose.waitUntil(15_000) { model.selectedOpportunity.value == null }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("opportunity_list").fetchSemanticsNodes().isNotEmpty() }
        val card = "opportunity_card_${saved.id}"
        compose.onNodeWithTag("opportunity_list").performScrollToNode(hasTestTag(card))
        compose.onNodeWithTag(card).performClick()
        detail.performScrollToNode(hasTestTag("opportunity_status_EXPLORING"))
        compose.onNodeWithTag("opportunity_status_EXPLORING").assertIsSelected()
        detail.performScrollToNode(hasTestTag("opportunity_deadline_flag"))
        compose.onNodeWithTag("opportunity_deadline_flag").assertIsOn()
        detail.performScrollToNode(hasTestTag("opportunity_notes_input"))
        compose.onNodeWithTag("opportunity_notes_input").assertTextContains(notes)
        Espresso.pressBack()
    }

    @Test
    fun interviewExampleDoesNotOverwriteTypedDraftAndExitRequiresConfirmation() {
        awaitOfflineHome()
        compose.onNodeWithTag("nav_interview").performClick()
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasTestTag("start_interview_button"))
        compose.onNodeWithTag("start_interview_button").performClick()
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasTestTag("interview_answer_input"))
        val draft = "QA user-authored interview answer."
        compose.onNodeWithTag("interview_answer_input").performTextInput(draft)
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasText("Insert Locking Sample"))
        compose.onNodeWithText("Insert Locking Sample").assertIsNotEnabled()
        compose.onNodeWithText("Start Mic").assertDoesNotExist()
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasTestTag("end_interview_button"))
        compose.onNodeWithTag("end_interview_button").performClick()
        compose.onNodeWithText("Keep practicing").performClick()
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasTestTag("interview_answer_input"))
        compose.onNodeWithTag("interview_answer_input").assertTextContains(draft)
        compose.onNodeWithTag("interview_screen_list").performScrollToNode(hasTestTag("end_interview_button"))
        compose.onNodeWithTag("end_interview_button").performClick()
        compose.onNodeWithText("Discard draft").performClick()
    }
}
