package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class EditorialDashboardTest {
    @get:Rule
    val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 0f
    })

    @Test
    fun zeroMotionScaleLeavesCompassStaticAfterEntry() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                EditorialDashboardIntro(name = null, role = null, hasReadinessScore = false,
                    onNavigate = {})
            }
        }
        compose.mainClock.advanceTimeBy(48)
        val compass = compose.onNodeWithTag("editorial_compass")
        val before = compass.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(700)
        assertTrue("Reduced motion must leave the compass static",
            before.sameAs(compass.captureToImage().asAndroidBitmap()))
    }

    @Test
    fun honestEmptyStateRetainsAssessmentResumeAndInterviewActions() {
        val routes = mutableListOf<String>()
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    EditorialDashboardIntro(
                        name = null,
                        role = null,
                        hasReadinessScore = false,
                        onNavigate = { routes.add(it) }
                    )
                }
            }
        }
        compose.onNodeWithTag(BAUHAUS_DASHBOARD_HEADING_TAG).assertIsDisplayed()
        compose.onNodeWithText("Not evaluated yet").assertExists()
        compose.onNodeWithTag("editorial_assessment_action").performClick()
        compose.onNodeWithTag("editorial_resume_action").performScrollTo().performClick()
        compose.onNodeWithTag("editorial_interview_action").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("career", "resume", "interview"), routes) }
    }
}

@OptIn(ExperimentalTestApi::class)
class EditorialDashboardMotionTest {
    @get:Rule
    val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 1f
    })

    @Test
    fun compassMovesOnceAndReturnsToRest() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                EditorialDashboardIntro(name = null, role = null, hasReadinessScore = false,
                    onNavigate = {})
            }
        }
        compose.mainClock.advanceTimeByFrame()
        val compass = compose.onNodeWithTag("editorial_compass")
        val initial = compass.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(240)
        assertFalse("The decorative compass should settle with a subtle movement",
            initial.sameAs(compass.captureToImage().asAndroidBitmap()))
        compose.mainClock.advanceTimeBy(600)
        assertTrue("The settled compass should preserve its intended static position",
            initial.sameAs(compass.captureToImage().asAndroidBitmap()))
    }
}
