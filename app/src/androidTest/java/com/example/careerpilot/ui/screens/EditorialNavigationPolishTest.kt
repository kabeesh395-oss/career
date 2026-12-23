package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EditorialNavigationPolishTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dockMaintainsAllFourAccessibleDestinationsAndSelection() {
        val routes = mutableListOf<String>()
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var selected by remember { mutableStateOf("dashboard") }
                EditorialNavigationBar(selectedRoute = selected, onSelect = {
                    routes.add(it)
                    selected = it
                })
            }
        }
        compose.onNodeWithTag("nav_dashboard").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("nav_resume").performClick().assertIsSelected()
        compose.onNodeWithTag("nav_interview").performClick().assertIsSelected()
        compose.onNodeWithTag("nav_hub").performClick().assertIsSelected()
        compose.onNodeWithTag("nav_dashboard").assertIsNotSelected().performClick()
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
        compose.runOnIdle { assertEquals(listOf("resume", "interview", "hub", "dashboard"), routes) }
    }

    @Test
    fun readinessStepsLinkToRealScreensWithoutInventingACompletedScore() {
        val routes = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    EditorialBrandTitle()
                    EditorialDashboardIntro(null, null, false, { routes.add(it) }, animateCompass = false)
                }
            }
        }
        compose.onNodeWithTag("editorial_brand_mark", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Not evaluated yet").assertExists()
        compose.onNodeWithTag("editorial_step_career").performScrollTo().performClick()
        compose.onNodeWithTag("editorial_step_audit").performScrollTo().performClick()
        compose.onNodeWithTag("editorial_step_roadmap").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("career", "audit", "roadmap"), routes) }
    }
}
