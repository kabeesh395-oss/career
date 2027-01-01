package com.example.careerpilot.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.example.careerpilot.ui.theme.TextPrimary
import com.example.careerpilot.ui.theme.AccentCyan
import com.example.careerpilot.ui.theme.PrimaryBlueGlow
import com.example.careerpilot.ui.theme.WarningAmber
import org.junit.Rule
import org.junit.Test

class SalaryNegotiatorLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun compensationSummaryKeepsAllValuesVisibleOnNarrowPhone() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    CompensationSummaryGrid(
                        values = listOf(
                            CompSummaryValue("Base Salary", "\$120,000", TextPrimary),
                            CompSummaryValue("Annual RSU", "\$40,000", AccentCyan),
                            CompSummaryValue("Sign-On", "\$10,000", WarningAmber),
                            CompSummaryValue("Annual Bonus", "\$12,000", PrimaryBlueGlow)
                        )
                    )
                }
            }
        }

        listOf("Base Salary", "Annual RSU", "Sign-On", "Annual Bonus").forEach { label ->
            compose.onNodeWithText(label).assertIsDisplayed()
        }
    }
}
