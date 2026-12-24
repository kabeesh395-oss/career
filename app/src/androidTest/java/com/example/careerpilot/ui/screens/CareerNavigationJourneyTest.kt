package com.example.careerpilot.ui.screens

import androidx.compose.ui.test.*
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerNavigationJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun home() {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithTag("nav_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun swipeTabsAndLongPressShortcutNavigateThroughActualApp() {
        home()
        compose.onNodeWithTag("editorial_tab_strip").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("nav_resume").assertIsSelected()
        compose.onNodeWithTag("editorial_tab_strip").performTouchInput {
            swipe(Offset(width * .20f, center.y), Offset(width * .80f, center.y))
        }
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
        // A second right swipe must also work when neither endpoint is Home.
        compose.onNodeWithTag("nav_interview").performClick()
        compose.onNodeWithTag("editorial_tab_strip").performTouchInput {
            swipe(Offset(width * .20f, center.y), Offset(width * .80f, center.y))
        }
        compose.onNodeWithTag("nav_resume").assertIsSelected()
        compose.onNodeWithTag("nav_dashboard").performClick().assertIsSelected()
        compose.onNodeWithTag("nav_dashboard").performTouchInput { longClick() }
        compose.onNodeWithTag("shortcut_roadmap").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        // If this emulator uses Android gesture navigation, actually inject an edge-back swipe.
        // No edge gesture is intercepted by the dock or side drawer.
        val navigationMode = Settings.Secure.getInt(compose.activity.contentResolver, "navigation_mode", -1)
        android.util.Log.i("CareerNavQA", "System navigation mode: $navigationMode")
        if (navigationMode == 2) {
            compose.onRoot().performTouchInput {
                swipe(Offset(1f, center.y), Offset(width * .55f, center.y), durationMillis = 350)
            }
        } else {
            Espresso.pressBack()
        }
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
    }

    @Test fun explicitMenuDrawerAndBottomSearchOpenRealDestinationsAndBackClosesOverlays() {
        home()
        compose.onNodeWithTag("nav_shortcuts").performClick()
        compose.onNodeWithTag("shortcut_roadmap").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithTag("shortcut_roadmap").assertDoesNotExist()

        compose.onNodeWithTag("career_drawer_button").performClick()
        compose.onNodeWithTag("career_close_drawer").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithTag("career_close_drawer").assertIsNotDisplayed()
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
        compose.onNodeWithTag("career_drawer_button").performClick()
        compose.onNodeWithTag("career_close_drawer").assertIsDisplayed().performClick()
        compose.onNodeWithTag("career_close_drawer").assertIsNotDisplayed()
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
        compose.onNodeWithTag("career_drawer_button").performClick()
        compose.onNodeWithTag("drawer_resume").assertIsDisplayed().performClick()
        compose.onNodeWithTag("nav_resume").assertIsSelected()
        compose.onNodeWithTag("nav_search").performClick()
        compose.onNodeWithTag("career_tool_query").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithTag("career_tool_query").assertDoesNotExist()
        compose.onNodeWithTag("nav_search").performClick()
        compose.onNodeWithTag("career_tool_query").performTextInput("job tracker")
        compose.onNodeWithTag("search_applications").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav_resume").assertIsSelected()
    }

    @Test fun realVerticalScrollCompactsDockAndTitleWithoutRemovingTargets() {
        home()
        val full = compose.onNodeWithTag("editorial_dock").fetchSemanticsNode().boundsInRoot.height
        val brandFull = compose.onNodeWithTag("editorial_brand_mark", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithTag("career_home_scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        val compact = compose.onNodeWithTag("editorial_dock").fetchSemanticsNode().boundsInRoot.height
        val brandCompact = compose.onNodeWithTag("editorial_brand_mark", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        assertTrue("Dock should compact after a real scroll: $full -> $compact", compact < full)
        assertTrue("Brand should shrink after a real scroll: $brandFull -> $brandCompact", brandCompact < brandFull)
        listOf("nav_dashboard", "nav_resume", "nav_interview", "nav_hub", "nav_search", "nav_shortcuts").forEach {
            compose.onNodeWithTag(it).assertIsDisplayed()
        }
        compose.onNodeWithTag("career_home_scroll").performTouchInput { swipeDown() }
        compose.waitForIdle()
        val restored = compose.onNodeWithTag("editorial_dock").fetchSemanticsNode().boundsInRoot.height
        assertTrue("Dock expands when scrolling back", restored > compact)
    }
}
