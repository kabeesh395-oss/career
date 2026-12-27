package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.Color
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
    fun narrowCompactDockKeepsFiveTargetsAtLeast48Dp() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    EditorialNavigationBar("dashboard", {}, compact = true)
                }
            }
        }
        val minimum = with(compose.density) { 48.dp.toPx() } - 1f
        listOf("nav_dashboard", "nav_resume", "nav_interview", "nav_hub", "nav_search").forEach { tag ->
            val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("$tag width: ${node.boundsInRoot.width}", node.boundsInRoot.width >= minimum)
            assertTrue("$tag height: ${node.boundsInRoot.height}", node.boundsInRoot.height >= minimum)
        }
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
    @Test fun shortStatusLabelStaysOnOneLine() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(320.dp)) {
                    Column(Modifier.width(96.dp)) {
                        com.example.careerpilot.ui.components.StatusBadge("READY", "success")
                        com.example.careerpilot.ui.components.StatusBadge("ACTIVE", Color.Green)
                    }
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                        Column(Modifier.width(96.dp)) {
                            com.example.careerpilot.ui.components.StatusBadge("VERIFIED", "success")
                        }
                    }
                }
            }
        }
        // Measure the actual text layout, not its semantics bounds: inherited
        // line height and density can make a single line taller than 24 dp.
        for (label in listOf("READY", "ACTIVE", "VERIFIED")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$label must remain one line", 1, layout.lineCount)
            // MultiParagraph.width can be the available paragraph width, not
            // the actual glyph extent. At 420 dpi, the prior failure reported
            // 210px (exactly the 80dp content constraint) for a 90px READY node.
            // Check every rendered character and line end instead: this fails
            // for real clipping or ellipsis without mistaking empty paragraph space for text.
            val details = "size=${layout.size}, paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height}, density=${layout.layoutInput.density}, font=${layout.layoutInput.style.fontSize}, constraints=${layout.layoutInput.constraints}"
            assertEquals("$label full text must be visible: $details", label.length, layout.getLineEnd(0, visibleEnd = true))
            assertTrue("$label must not be ellipsized: $details", !layout.isLineEllipsized(0))
            assertTrue("$label must fit vertically: $details", !layout.didOverflowHeight)
            val pixelTolerance = 1f // paragraph/layout pixel rounding only
            for (index in label.indices) {
                val bounds = layout.getBoundingBox(index)
                assertTrue("$label character $index outside visible text: $bounds; $details",
                    bounds.left >= -pixelTolerance &&
                    bounds.right <= layout.size.width + pixelTolerance &&
                    bounds.top >= -pixelTolerance &&
                    bounds.bottom <= layout.size.height + pixelTolerance)
            }
        }
    }

}
