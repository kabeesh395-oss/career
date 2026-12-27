package com.example.careerpilot.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HubNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun allHubCardsOpenTheirOwnUniqueRoutes() {
        val routes = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HubScreen(onNavigate = { routes.add(it) }, modifier = Modifier.testTag("hub_list_test"))
            }
        }

        val expected = listOf("career", "roadmap", "market", "audit", "sandbox", "sprints", "peers", "negotiator", "opportunities", "projects", "learning", "applications")
        for (route in expected) {
            val tag = "hub_item_" + route
            compose.onNodeWithTag("hub_list_test").performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
        }

        compose.runOnIdle {
            assertEquals(expected, routes)
        }
    }
    @Test
    fun drawerOwnsExportAndIntegrationsWithoutPrimaryOrHubDuplicates() {
        val routes = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                CareerDrawerContent(selectedRoute = "dashboard", onClose = {}, onNavigate = { routes.add(it) })
            }
        }

        compose.onNodeWithTag("drawer_export").performClick()
        compose.onNodeWithTag("drawer_integrations").performClick()
        for (route in careerHubRoutes + destinations.map { it.route } + "profile") {
            compose.onNodeWithTag("drawer_$route").assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(listOf("export", "integrations"), routes) }
    }
}
