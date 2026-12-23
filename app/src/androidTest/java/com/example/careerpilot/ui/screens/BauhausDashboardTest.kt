package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BauhausDashboardTest {
    @get:Rule
    val compose = createComposeRule()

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
        compose.onNodeWithText("CAREER HUB  /  YOUR NEXT MOVE").assertIsDisplayed()
        compose.onNodeWithText("Welcome, Kabeesh").assertIsDisplayed()
        compose.onNodeWithText("Android Developer").assertIsDisplayed()
        compose.onNodeWithText("Build evidence. Find your next step.").assertIsDisplayed()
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
