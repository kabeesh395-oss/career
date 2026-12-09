package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.JobApplication
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.remote.gemini.GeminiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GeneratedOutreachLetter(
    val company: String,
    val roleTitle: String,
    val subjectLine: String,
    val linkedInInMail: String,
    val tailoredCoverLetter: String,
    val keySkillsHighlighted: List<String>
)

object AiCareerAssistant {

    suspend fun generateOutreachAndCoverLetterWithAi(
        app: JobApplication,
        profile: UserProfile,
        skills: List<String>
    ): GeneratedOutreachLetter = withContext(Dispatchers.IO) {
        val baseLetter = generateOutreachAndCoverLetter(app, profile, skills)

        if (!GeminiClient.hasValidApiKey()) {
            return@withContext baseLetter
        }

        try {
            val systemPrompt = """
                You are a factual career-writing assistant. Rewrite only facts explicitly supplied in the profile, skills, job application and base draft.
                Never invent employers, job titles, projects, achievements, metrics, percentages, uptime, company facts, certifications, tools, seniority or outcomes.
                Do not imply professional experience that is not recorded. If information is missing, omit it.
                Do not add achievement bullets. Preserve the company and role exactly.
                Return ONLY valid JSON with subjectLine, linkedInInMail and tailoredCoverLetter string fields.
            """.trimIndent()

            val prompt = """
                Candidate Name: ${profile.fullName}
                Experience: ${profile.experienceYears} years
                Target Role: ${app.roleTitle}
                Target Company: ${app.company}
                Key Skills: ${skills.joinToString(", ")}
                Headline: ${profile.headline}
                Base subject: ${baseLetter.subjectLine}
                Base InMail: ${baseLetter.linkedInInMail}
                Base cover letter: ${baseLetter.tailoredCoverLetter}
            """.trimIndent()

            val rawResponse = GeminiClient.generateText(prompt, systemPrompt) ?: return@withContext baseLetter
            val cleanJson = rawResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val json = JSONObject(cleanJson)

            val subject = json.optString("subjectLine", baseLetter.subjectLine)
            val inMail = json.optString("linkedInInMail", baseLetter.linkedInInMail)
            val coverLetter = json.optString("tailoredCoverLetter", baseLetter.tailoredCoverLetter)

            val candidate = baseLetter.copy(
                subjectLine = subject,
                linkedInInMail = inMail,
                tailoredCoverLetter = coverLetter
            )
            if (isGrounded(candidate, baseLetter, app)) candidate else baseLetter
        } catch (e: Exception) {
            baseLetter
        }
    }

    fun generateOutreachAndCoverLetter(
        app: JobApplication,
        profile: UserProfile,
        skills: List<String>
    ): GeneratedOutreachLetter {
        val topSkills = skills.map(String::trim).filter(String::isNotEmpty).distinct().take(4)
        val skillsSummary = topSkills.takeIf { it.isNotEmpty() }?.joinToString(", ")
            ?: "the skills and education recorded in my current profile"
        val experienceSummary = if (profile.experienceYears > 0f) {
            "My profile records ${profile.experienceYears} years of experience."
        } else {
            "I am an early-career candidate and would welcome the opportunity to demonstrate my current skills and learning."
        }
        val headline = profile.headline.trim().takeIf(String::isNotEmpty)
        val education = profile.education.trim().takeIf(String::isNotEmpty)
        val subject = "${app.roleTitle} Application — ${profile.fullName}"

        val inMail = buildString {
            appendLine("Hi ${app.company} Recruiting Team,")
            appendLine()
            appendLine("I am interested in the ${app.roleTitle} opportunity at ${app.company}.")
            appendLine("My profile highlights $skillsSummary.")
            appendLine(experienceSummary)
            appendLine("I would appreciate the opportunity to discuss how my current skills and background align with the role.")
            appendLine()
            appendLine("Best regards,")
            appendLine(profile.fullName)
            if (profile.email.isNotBlank()) appendLine(profile.email)
        }.trim()

        val coverLetter = buildString {
            appendLine("Dear Hiring Team at ${app.company},")
            appendLine()
            appendLine("I am applying for the ${app.roleTitle} role at ${app.company}.")
            if (headline != null) appendLine("My profile headline is: $headline.")
            if (education != null) appendLine("My recorded education is: $education.")
            appendLine("The skills currently listed in my profile include $skillsSummary.")
            appendLine(experienceSummary)
            appendLine()
            appendLine("I would welcome the opportunity to discuss the role and provide relevant examples from my actual work and project history.")
            appendLine()
            appendLine("Sincerely,")
            appendLine(profile.fullName)
            if (profile.email.isNotBlank()) appendLine(profile.email)
        }.trim()

        return GeneratedOutreachLetter(app.company, app.roleTitle, subject, inMail, coverLetter, topSkills)
    }

    private fun isGrounded(
        candidate: GeneratedOutreachLetter,
        base: GeneratedOutreachLetter,
        app: JobApplication
    ): Boolean {
        val candidateText = listOf(candidate.subjectLine, candidate.linkedInInMail, candidate.tailoredCoverLetter)
            .joinToString(" ").lowercase()
        val baseText = listOf(base.subjectLine, base.linkedInInMail, base.tailoredCoverLetter)
            .joinToString(" ").lowercase()
        if (candidate.subjectLine.isBlank() || candidate.linkedInInMail.isBlank() || candidate.tailoredCoverLetter.isBlank()) return false
        if (!candidateText.contains(app.company.lowercase()) || !candidateText.contains(app.roleTitle.lowercase())) return false
        if (candidateText.contains("alexchen") || candidateText.contains("99.9%") || candidateText.contains("millions of")) return false
        val numericClaims = Regex("""\b\d+(?:\.\d+)?%?\b""").findAll(candidateText).map { it.value }.toSet()
        val allowedNumbers = Regex("""\b\d+(?:\.\d+)?%?\b""").findAll(baseText).map { it.value }.toSet()
        if (!allowedNumbers.containsAll(numericClaims)) return false
        val unsupportedClaims = listOf(
            "architected", "optimized", "reduced latency", "increased uptime", "high-availability",
            "production services", "led a team", "managed a team", "delivered", "launched",
            "deployed", "scaled", "achieved", "automated", "migrated", "improved"
        )
        return unsupportedClaims.none { candidateText.contains(it) && !baseText.contains(it) }
    }
    /** Deterministic rubric evaluation; this method does not call a generative AI model. */
    fun evaluateInterviewAnswerWithAi(
        question: String,
        userAnswer: String,
        category: String
    ): Triple<Int, String, String> {
        val lower = userAnswer.lowercase()
        var score = 75
        val feedbackBuilder = StringBuilder()
        var followUpProbe = ""

        if (lower.contains("tradeoff") || lower.contains("trade-off") || lower.contains("latency") || lower.contains("throughput")) {
            score += 10
            feedbackBuilder.append("Strong articulation of architectural trade-offs. ")
        } else {
            score -= 5
            feedbackBuilder.append("Notice: You could strengthen this by explicitly contrasting latency vs. consistency trade-offs. ")
        }

        if (lower.contains("redis") || lower.contains("kafka") || lower.contains("lock") || lower.contains("mutex") || lower.contains("cache") || lower.contains("sharding")) {
            score += 10
            feedbackBuilder.append("Concrete technical mechanisms identified. ")
        }

        if (lower.contains("metrics") || lower.contains("sla") || lower.contains("slo") || lower.contains("%") || lower.contains("monitoring")) {
            score += 5
            feedbackBuilder.append("Included telemetry and operational observability. ")
        }

        val clampedScore = score.coerceIn(60, 98)

        followUpProbe = when {
            category.contains("Concurrency", ignoreCase = true) || lower.contains("lock") ->
                "Follow-up: How do you prevent split-brain execution if the node holding the distributed lock encounters an unexpected 10-second JVM Stop-the-World GC pause before releasing it?"
            category.contains("Cache", ignoreCase = true) || lower.contains("cache") ->
                "Follow-up: Suppose a celebrity user account causes an unexpected 100x hotkey spike. How does your caching topology prevent downstream database collapse during cache invalidation?"
            category.contains("Database", ignoreCase = true) || lower.contains("shard") ->
                "Follow-up: When rebalancing your hash ring with virtual nodes, how do you handle in-flight concurrent writes during the data migration window without data corruption?"
            else ->
                "Follow-up: If your primary cloud region suffers a complete network partition, what is your fallback mechanism for maintaining read availability while preventing dirty writes?"
        }

        return Triple(clampedScore, feedbackBuilder.toString().trim(), followUpProbe)
    }
}

