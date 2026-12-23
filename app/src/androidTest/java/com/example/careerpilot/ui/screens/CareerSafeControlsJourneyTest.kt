package com.example.careerpilot.ui.screens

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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.MainActivity
import com.example.careerpilot.ui.viewmodel.CareerViewModel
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
        compose.onNodeWithText("Changing or resetting account passwords is not implemented in this build. Do not enter your password here.").assertExists()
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
