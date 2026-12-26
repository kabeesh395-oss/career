package com.example.careerpilot.ui.screens

import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.MainActivity
import com.example.careerpilot.ui.viewmodel.CareerViewModel
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerLoginJourneyTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun cleanGuestCanEnterProfileAndReturnToSignInWithoutCloudAuth() {
        compose.runOnIdle {
            val model = ViewModelProvider(compose.activity)[CareerViewModel::class.java]
            assumeFalse("Offline fixture must not use actual Firebase data", model.isFirebaseConfigured())
        }
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithTag("nav_hub").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("topbar_profile_btn").performClick()
        compose.onNodeWithTag("career_login_heading").assertIsDisplayed()
        compose.onNodeWithTag("career_login_local").performScrollTo().performClick()
        compose.onNodeWithText("Career Profile & Calibration").assertIsDisplayed()
        compose.onNodeWithTag("profile_open_auth").performClick()
        compose.onNodeWithTag("career_login_heading").assertIsDisplayed()
    }
}
