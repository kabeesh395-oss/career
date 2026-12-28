package com.example.careerpilot.ui.screens

import androidx.compose.ui.test.*
import android.provider.Settings
import android.graphics.Point
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowInsets
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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

    private fun exerciseDockAndOpenRoadmap() {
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
        compose.onNodeWithTag("career_home_scroll").performScrollToNode(hasTestTag("editorial_step_roadmap"))
        compose.onNodeWithTag("editorial_step_roadmap").performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test fun swipeTabsAndContextualRoadmapNavigateThroughActualApp() {
        home()
        exerciseDockAndOpenRoadmap()
        // Verify actual navigation-controller stack via the platform key Back path.
        // A distinct test below uses a true OS gesture rather than Compose view injection.
        Espresso.pressBack()
        compose.onNodeWithTag("nav_dashboard").assertIsSelected()
    }

    @Test fun actualAndroidEdgeBackGestureReturnsFromRoadmapWithoutLeavingApp() {
        home()
        val activity = compose.activity
        val expectedPackage = activity.packageName
        val navigationMode = Settings.Secure.getInt(activity.contentResolver, "navigation_mode", -1)
        assertEquals("This gesture QA requires Android gesture navigation (mode 2); no key fallback.", 2, navigationMode)
        check(Build.VERSION.SDK_INT >= 30) { "Physical edge QA requires API 30+ to inspect gesture insets" }

        // Reproduce the identical saved-tab restoration and shortcut route sequence.
        exerciseDockAndOpenRoadmap()
        compose.onNodeWithTag("nav_dashboard").assertIsNotSelected()

        // Compose performTouchInput dispatches MotionEvents directly to the app view;
        // it cannot test OS edge interception. UiAutomation's shell input goes through
        // Android InputManager to the actual display, including SystemUI.
        val geometry = compose.runOnIdle {
            val display = Point()
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay.getRealSize(display)
            val decor = activity.window.decorView
            val location = IntArray(2).also { decor.getLocationOnScreen(it) }
            val leftInset = decor.rootWindowInsets
                ?.getInsets(WindowInsets.Type.systemGestures())?.left ?: 0
            intArrayOf(display.x, display.y, location[0], location[1],
                decor.width, decor.height, leftInset)
        }
        val screenWidth = geometry[0]
        val screenHeight = geometry[1]
        val originX = geometry[2]
        val originY = geometry[3]
        val decorWidth = geometry[4]
        val decorHeight = geometry[5]
        val leftInset = geometry[6]
        assertTrue("Device must report a real left system-gesture inset: $leftInset", leftInset > 4)
        val startX = 3
        val y = (originY + decorHeight / 2).coerceIn(1, screenHeight - 2)
        val endX = screenWidth / 2
        assertTrue("The swipe starts inside the system edge and ends in the app interior",
            startX < leftInset && endX > leftInset && endX < screenWidth)

        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun foregroundPackage(): String? = automation.rootInActiveWindow?.packageName?.toString()
        val scenario = compose.activityRule.scenario
        compose.waitUntil(timeoutMillis = 5_000) { foregroundPackage() == expectedPackage }
        assertEquals(Lifecycle.State.RESUMED, scenario.state)
        android.util.Log.i("CareerNavQA", "Before physical edge: mode=$navigationMode package=${foregroundPackage()} " +
            "lifecycle=${scenario.state} display=${screenWidth}x${screenHeight} origin=$originX,$originY " +
            "decor=${decorWidth}x${decorHeight} leftInset=$leftInset swipe=$startX,$y->$endX,$y")

        try {
            val started = SystemClock.elapsedRealtime()
            val command = "input touchscreen swipe $startX $y $endX $y 450"
            val output = ParcelFileDescriptor.AutoCloseInputStream(
                automation.executeShellCommand(command)
            ).bufferedReader().use { it.readText() }.trim()
            val elapsed = SystemClock.elapsedRealtime() - started
            android.util.Log.i("CareerNavQA", "Physical input completed in ${elapsed}ms; output=$output")
            assertTrue("Physical input shell command errored: $output", output.isEmpty())
            assertTrue("Swipe must take real device time, not Compose test-clock time: ${elapsed}ms", elapsed >= 400)

            // SystemUI gesture delivery and predictive animations are asynchronous to Compose.
            // Wait for the actual requested destination AND foreground package/lifecycle.
            compose.waitUntil(timeoutMillis = 8_000) {
                scenario.state == Lifecycle.State.RESUMED &&
                    foregroundPackage() == expectedPackage &&
                    compose.onAllNodes(hasTestTag("nav_dashboard") and isSelected())
                        .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("nav_dashboard").assertIsSelected()
            compose.onNodeWithContentDescription("Back").assertDoesNotExist()
            assertEquals(expectedPackage, foregroundPackage())
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        } finally {
            // Log before ActivityScenario teardown, so teardown cannot masquerade as an OS exit.
            android.util.Log.i("CareerNavQA", "After physical edge: package=${foregroundPackage()} " +
                "lifecycle=${scenario.state}")
        }
    }

    @Test fun explicitMenuDrawerAndBottomSearchOpenRealDestinationsAndBackClosesOverlays() {
        home()
        compose.onNodeWithTag("nav_shortcuts").assertDoesNotExist()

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
        compose.onNodeWithTag("drawer_resume").assertDoesNotExist()
        compose.onNodeWithTag("drawer_integrations").assertIsDisplayed()
        compose.onNodeWithTag("drawer_export").assertIsDisplayed()
        compose.onNodeWithTag("career_close_drawer").performClick()
        compose.onNodeWithTag("nav_resume").performClick().assertIsSelected()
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
        listOf("nav_dashboard", "nav_resume", "nav_interview", "nav_hub", "nav_search").forEach {
            compose.onNodeWithTag(it).assertIsDisplayed()
        }
        compose.onNodeWithTag("career_home_scroll").performTouchInput { swipeDown() }
        compose.waitForIdle()
        val restored = compose.onNodeWithTag("editorial_dock").fetchSemanticsNode().boundsInRoot.height
        assertTrue("Dock expands when scrolling back", restored > compact)
    }
    @Test fun jobPreviewRequiresSkillsOutsideContactAddresses() {
        home()
        compose.onNodeWithTag("nav_resume").performClick()
        compose.onNodeWithText("Job Matcher").performClick()
        compose.onNodeWithTag("paste_jd").performClick()
        val field = compose.onNodeWithTag("custom_jd_text")
        field.performScrollTo().performClick().performTextInput("Apply to java@go.example")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithText("Compute Match").assertIsNotEnabled()
        compose.onNodeWithText("No supported skills found. Include specific tools or technologies.")
            .performScrollTo().assertIsDisplayed()
        field.performScrollTo().performTextReplacement("Kotlin. Apply to java@go.example")
        Espresso.closeSoftKeyboard()
        compose.onNodeWithText("Detected skills · Kotlin").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Compute Match").assertIsEnabled()
    }

    @Test fun uploadStartsWithoutPreloadedExampleFiles() {
        home()
        compose.onNodeWithTag("nav_resume").performClick()
        compose.onNodeWithText("PDF Upload").performClick()
        compose.onNodeWithTag("browse_resume_files_button").assertIsDisplayed()
        compose.onNodeWithText("Fictional practice resumes").assertDoesNotExist()
        compose.onNodeWithText("Load example").assertDoesNotExist()
        compose.onNodeWithTag("toggle_resume_examples").assertDoesNotExist()
        compose.onNodeWithText("1-Tap Preloaded Candidate Resumes").assertDoesNotExist()
    }

}
