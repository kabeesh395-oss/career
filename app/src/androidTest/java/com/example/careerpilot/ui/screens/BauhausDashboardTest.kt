package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class BauhausDashboardTest {
    @get:Rule
    val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 1f
    })

    @Test
    fun redesignedHeroDisplaysWorkspaceAndTarget() {
        compose.setContent {
            MaterialTheme {
                BauhausDashboardHero(
                    name = "Welcome, Kabeesh",
                    role = "Android Developer",
                    animate = false
                )
            }
        }
        compose.onNodeWithTag(BAUHAUS_DASHBOARD_HEADING_TAG).assertIsDisplayed()
        compose.onNodeWithText("CAREER HUB  /  YOUR NEXT MOVE").assertIsDisplayed()
        compose.onNodeWithText("Welcome, Kabeesh").assertIsDisplayed()
        compose.onNodeWithText("Android Developer").assertIsDisplayed()
        compose.onNodeWithText("Build evidence. Find your next step.").assertIsDisplayed()
    }

    @Test
    fun accentMovesOnceThenReturnsToItsStaticAppearance() {
        setHeroForMotionTest(animate = true)
        val hero = compose.onNodeWithTag("motion_test_hero")
        val initial = hero.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(700)
        val midMotion = hero.captureToImage().asAndroidBitmap()
        assertFalse("The decorative highlight should move", initial.sameAs(midMotion))
        compose.mainClock.advanceTimeBy(900)
        assertTrue("The highlight should settle without changing the design",
            initial.sameAs(hero.captureToImage().asAndroidBitmap()))
    }

    @Test
    fun noMotionHeroRemainsVisuallyStatic() {
        setHeroForMotionTest(animate = false)
        val hero = compose.onNodeWithTag("motion_test_hero")
        val initial = hero.captureToImage().asAndroidBitmap()
        compose.mainClock.advanceTimeBy(700)
        assertTrue("The static hero should not animate",
            initial.sameAs(hero.captureToImage().asAndroidBitmap()))
    }

    private fun setHeroForMotionTest(animate: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                BauhausDashboardHero(
                    name = "Welcome, Kabeesh",
                    role = "Android Developer",
                    modifier = Modifier.testTag("motion_test_hero"),
                    animate = animate
                )
            }
        }
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun taskTileShowsRealTitleAndKeepsCompletionActionInDarkMode() {
        var completed = 0
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column {
                    BauhausRoadmapTask(
                        phase = 2,
                        title = "Practice Kotlin coroutines",
                        onComplete = { completed++ }
                    )
                }
            }
        }
        compose.onNodeWithText("Practice Kotlin coroutines").assertIsDisplayed()
        compose.onNodeWithContentDescription("Mark completed").performClick()
        compose.runOnIdle { assertEquals(1, completed) }
    }
}
