package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.SalaryNegotiationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SalaryNegotiationEngineTest {
    @Test
    fun calculatorStartsWithNoAssumedOfferOrMarketValues() {
        val state = SalaryNegotiationState()
        assertEquals(0.0, state.baseSalary, 0.0)
        assertEquals(0.0, state.equityGrant, 0.0)
        assertEquals(0.0, state.signOn, 0.0)
        assertEquals(0.0, state.bonusPercent, 0.0)

        val result = SalaryNegotiationEngine.calculateCompensation(
            state.baseSalary,
            state.equityGrant,
            state.signOn,
            state.bonusPercent
        )
        assertEquals(0.0, result.year1TotalComp, 0.0)
        assertEquals(0.0, result.fourYearTotalComp, 0.0)
    }

    @Test
    fun negotiationTemplatesDoNotClaimBuiltInMarketPercentilesOrAssumeUsd() {
        val content = SalaryNegotiationEngine.SCENARIOS.joinToString(" ") {
            listOf(it.title, it.description, it.strategicLeverage, it.counterRecommendation,
                it.targetAdjustmentFormula, it.emailTemplate, it.verbalScript).joinToString(" ")
        }
        assertFalse(content.contains("75th percentile", ignoreCase = true))
        assertFalse(content.contains("$"))
        assertFalse(content.contains("proven background architecting", ignoreCase = true))
    }
}
