package com.example.careerpilot.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CareerLoginScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emailFormRetainsValidationPasswordVisibilityAndRealCallback() {
        val calls = mutableListOf<Pair<String,String>>()
        compose.setContent {
            MaterialTheme {
                CareerLoginScreen(false, { email, pass -> calls.add(email to pass) }, { _, _, _ -> },
                    {}, {}, {})
            }
        }
        compose.onNodeWithTag("auth_email_method").performScrollTo().performClick()
        compose.onNodeWithTag("email_auth_submit_button").performScrollTo().performClick()
        compose.onNodeWithText("Email is required").assertExists()
        compose.onNodeWithText("Password is required").assertExists()
        compose.onNodeWithTag("auth_email_field").performScrollTo().performTextInput("synthetic@example.test")
        compose.onNodeWithTag("auth_password_field").performScrollTo().performTextInput("Synthetic123")
        compose.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Hide password").assertExists()
        compose.onNodeWithTag("email_auth_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("synthetic@example.test" to "Synthetic123"), calls) }
    }

    @Test
    fun resetNeedsExplicitConfirmationAndDoesNotTriggerSignIn() {
        val attempts = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                CareerLoginScreen(false, { _, _ -> error("Unexpected login") }, { _, _, _ -> },
                    {}, {}, {}, onRequestReset = { address ->
                        attempts.add(address)
                        if (attempts.size == 1) "Try again" else null
                    })
            }
        }
        compose.onNodeWithTag("auth_email_method").performScrollTo().performClick()
        compose.onNodeWithTag("forgot_password").performScrollTo().performClick()
        compose.onNodeWithTag("send_reset_link").assertIsNotEnabled()
        compose.onNodeWithTag("reset_address").performTextInput("synthetic@example.test")
        compose.runOnIdle { assertEquals(0, attempts.size) }
        compose.onNodeWithTag("send_reset_link").performClick()
        compose.onNodeWithText("Try again").assertExists()
        compose.onNodeWithTag("send_reset_link").performClick()
        compose.onNodeWithText("Done").assertExists()
        compose.runOnIdle { assertEquals(List(2) { "synthetic@example.test" }, attempts) }
    }

    @Test
    fun chooserUsesOnlyExistingGoogleAndLocalOrEmailActions() {
        var google = 0
        var local = 0
        compose.setContent {
            MaterialTheme { CareerLoginScreen(false, { _, _ -> }, { _, _, _ -> },
                { google++ }, { local++ }, {}) }
        }
        compose.onNodeWithTag("career_login_heading").assertIsDisplayed()
        compose.onNodeWithTag("google_signin_button").performScrollTo().performClick()
        compose.onNodeWithTag("career_login_local").performScrollTo().performClick()
        compose.onNodeWithText("Continue with Apple").assertDoesNotExist()
        compose.onNodeWithText("Continue with phone").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, google); assertEquals(1, local) }
        compose.onNodeWithTag("career_login_create").performScrollTo().performClick()
        compose.onNodeWithTag("auth_name_field").assertExists()
    }

    @Test
    fun loadingDisablesProviderSubmission() {
        compose.setContent {
            MaterialTheme { CareerLoginScreen(true, { _, _ -> }, { _, _, _ -> }, {}, {}, {}) }
        }
        compose.onNodeWithTag("google_signin_button").assertIsNotEnabled()
        compose.onNodeWithTag("auth_email_method").assertIsNotEnabled()
    }
}
