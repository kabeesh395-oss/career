package com.example.careerpilot.data.repository

data class CompensationBreakdown(
    val baseSalary: Double,
    val equityTotalGrant: Double,
    val equityVestingYears: Int = 4,
    val signOnBonus: Double,
    val targetBonusPercent: Double,
    val relocationStipend: Double = 0.0
) {
    val annualEquity: Double get() = equityTotalGrant / equityVestingYears
    val annualBonusDollar: Double get() = baseSalary * (targetBonusPercent / 100.0)
    val year1TotalComp: Double get() = baseSalary + annualEquity + signOnBonus + annualBonusDollar + relocationStipend
    val recurringAnnualComp: Double get() = baseSalary + annualEquity + annualBonusDollar
    val fourYearTotalComp: Double get() = (baseSalary * 4) + equityTotalGrant + signOnBonus + (annualBonusDollar * 4) + relocationStipend
    val estimatedMonthlyPreTax: Double get() = year1TotalComp / 12.0
}

data class NegotiationScenario(
    val id: String,
    val title: String,
    val description: String,
    val strategicLeverage: String,
    val counterRecommendation: String,
    val targetAdjustmentFormula: String,
    val emailTemplate: String,
    val verbalScript: String
)

object SalaryNegotiationEngine {

    fun calculateCompensation(
        baseSalary: Double,
        equityGrant: Double,
        signOn: Double,
        bonusPercent: Double,
        relocation: Double = 0.0
    ): CompensationBreakdown {
        return CompensationBreakdown(
            baseSalary = baseSalary,
            equityTotalGrant = equityGrant,
            signOnBonus = signOn,
            targetBonusPercent = bonusPercent,
            relocationStipend = relocation
        )
    }

    val SCENARIOS = listOf(
        NegotiationScenario(
            id = "competing_offer",
            title = "Compare a Competing Offer",
            description = "You have a written competing offer and want to compare its actual compensation components.",
            strategicLeverage = "A documented competing offer provides a concrete comparison, but the employer is not obligated to match it.",
            counterRecommendation = "Use the competing offer's verified terms to request a specific adjustment to the total package.",
            targetAdjustmentFormula = "Compare verified total packages; request a reasoned adjustment.",
            emailTemplate = """Hi [Recruiter Name],

Thank you so much for extending the offer to join [Company Name] as [Role Title]! I am genuinely excited about the team's roadmap and the engineering challenges we discussed.

I am currently evaluating a concurrent offer from another firm offering a total Year 1 package of [Currency] [Target TC] (with [Currency] [Competing Base] base and [Currency] [Competing Equity] annual equity value).

Because [Company Name] remains my top choice due to the team culture and technical domain, if we can adjust the base compensation to [Currency] [Target Base] and increase the initial equity grant to [Currency] [Target Equity], I would be thrilled to sign immediately and withdraw from other processes.

Looking forward to your thoughts!

Best regards,
[Your Name]""",
            verbalScript = "I'm genuinely excited to work together, and [Company] is my #1 choice. However, I have a competing offer at [Currency] [TC]. If you can bridge the base to [Currency] [Target Base] and round up the equity grant, I'll sign the paperwork today."
        ),

        NegotiationScenario(
            id = "below_market_base",
            title = "Offer Below Your Researched Market Range",
            description = "Your offer appears below comparable compensation data you independently reviewed for the same location, role and level.",
            strategicLeverage = "Market comparisons are useful only when location, role, seniority, currency and compensation definitions are comparable.",
            counterRecommendation = "Use current, comparable sources you have verified. This tool does not supply market benchmarks or percentiles.",
            targetAdjustmentFormula = "Request an adjustment supported by comparable local market evidence.",
            emailTemplate = """Hi [Recruiter Name],

Thank you for putting this offer package together! I'm really looking forward to the opportunity to contribute to [Company Name]'s high-impact goals.

Based on the comparable compensation data I reviewed for [Location], [Role] and [Level], I was targeting a base salary in the [Currency] [Target Base Min]–[Target Base Max] range.

Is there flexibility to adjust the base salary to [Currency] [Target Base]? If base salary bands are constrained, I would also be open to structuring a [Currency] [Sign-on Amount] sign-on bonus to bridge the first-year difference.

Thank you again for advocating for me!

Best,
[Your Name]""",
            verbalScript = "Based on my track record optimizing system performance and current market benchmarks for this seniority, I was hoping to land at [Currency] [Target Base] base. Is there flexibility within the team's band to make that adjustment?"
        ),

        NegotiationScenario(
            id = "equity_heavy_swap",
            title = "High Growth Equity Multiplier (Pre-IPO / Scaleup)",
            description = "You believe in the company's valuation upside and want to maximize long-term equity / RSUs.",
            strategicLeverage = "Companies love candidates who ask for equity over cash because it signals long-term alignment and preserves company cash reserves.",
            counterRecommendation = "Compare the value, vesting schedule, liquidity and risk of the grant before requesting a change.",
            targetAdjustmentFormula = "Request a documented equity or vesting adjustment based on the actual grant terms.",
            emailTemplate = """Hi [Recruiter Name],

Thank you again for the offer! I am very bullish on [Company Name]'s growth and mission over the next 4+ years.

Because I want my incentives fully aligned with the company's long-term enterprise value, I would love to explore maximizing the equity portion of the package. Could we adjust the 4-year grant to [Currency] [Target Equity Grant] in stated grant value?

I am ready to commit long-term and build substantial value for the team.

Warmly,
[Your Name]""",
            verbalScript = "I'm exceptionally bullish on where the company is heading. I'd love to have more skin in the game. Could we explore increasing the 4-year equity grant to [Currency] [Target Equity]?"
        ),

        NegotiationScenario(
            id = "promotion_review_clause",
            title = "6-Month Early Promotion Review Clause",
            description = "If the company cannot budge on base compensation due to strict internal leveling bands.",
            strategicLeverage = "Reduces employer's upfront risk while locking in an expedited path to the next compensation tier upon meeting specific OKRs.",
            counterRecommendation = "Request a written review date and measurable criteria if the initial offer cannot be adjusted.",
            targetAdjustmentFormula = "Written review date, measurable criteria and agreed follow-up.",
            emailTemplate = """Hi [Recruiter Name],

I appreciate you sharing the constraints regarding the current leveling band. I completely understand.

Given the scope of high-priority milestones I will be driving in my first quarter, could we include a written performance and compensation review at the 6-month mark, with clear criteria and a named decision owner?

If a base adjustment is not possible, could we discuss a sign-on amount of [Currency] [SignOn]?

Thank you so much!

Best,
[Your Name]""",
            verbalScript = "I understand the band constraints. Would the team be open to adding a formal 6-month compensation review with written, measurable criteria agreed by both sides?"
        )
    )
}
