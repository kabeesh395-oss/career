package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ResumeAuditTabStripTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun narrowPhoneKeepsAllResumeDestinationsHorizontallyReachable() {
        var selected by mutableStateOf(0)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    ResumeAuditTabStrip(
                        selectedTab = selected,
                        onTabSelected = { selected = it }
                    )
                }
            }
        }

        compose.onNodeWithTag("resume_audit_tab_strip")
            .assertIsDisplayed()
            .assert(hasScrollAction())
            .performScrollToNode(hasTestTag("resume_audit_tab_4"))
        compose.onNodeWithTag("resume_audit_tab_4").assertIsDisplayed().performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(4, selected) }
    }
}
