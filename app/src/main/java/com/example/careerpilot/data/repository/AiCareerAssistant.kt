package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.JobApplication
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.remote.freeai.OpenRouterFreeClient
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

        if (!OpenRouterFreeClient.hasValidApiKey()) {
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

            val rawResponse = OpenRouterFreeClient.generateText(prompt, systemPrompt) ?: return@withContext baseLetter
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
    fun evaluateInterviewAnswerWithRubric(
        question: String,
        userAnswer: String,
        category: String
    ): Triple<Int, String, String> {
        val lower = userAnswer.lowercase()
        val terms = listOf("trade-off", "latency", "throughput", "redis", "kafka", "lock", "mutex", "cache", "sharding", "metrics", "sla", "slo", "monitoring")
        val matched = terms.count { lower.contains(it) }
        val wordCount = userAnswer.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        val termSignal = matched.toFloat() / terms.size
        val lengthSignal = minOf(wordCount, 120).toFloat() / 120f
        val practiceIndicator = (termSignal * 70f + lengthSignal * 30f).toInt().coerceIn(0, 100)

        val feedback = "Offline practice indicator only — not an AI evaluation or expert grade. " +
            "It detected $matched of " + terms.size + " generic technical terms across $wordCount words. " +
            "Keyword presence and answer length do not establish technical correctness, clarity, or job readiness."

        val followUp = when {
            category.contains("Concurrency", ignoreCase = true) || lower.contains("lock") ->
                "What race condition could occur in this approach, and how would you reproduce and test it?"
            category.contains("Cache", ignoreCase = true) || lower.contains("cache") || question.contains("cache", ignoreCase = true) ->
                "What happens if the cache is stale or unavailable, and how would you verify the fallback behavior?"
            category.contains("Database", ignoreCase = true) || lower.contains("shard") ->
                "What consistency and recovery guarantees does this design require, and how would you validate them?"
            else ->
                "What failure case would you test first, and what observable evidence would show the approach works?"
        }

        return Triple(practiceIndicator, feedback, "Follow-up: $followUp")
    }
}

