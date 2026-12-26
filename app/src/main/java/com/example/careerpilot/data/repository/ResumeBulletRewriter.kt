package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.BulletAnalysis
import com.example.careerpilot.data.model.BulletRewriteOption
import com.example.careerpilot.data.remote.freeai.OpenRouterFreeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ResumeBulletRewriter {

    private val WEAK_VERB_PATTERNS = listOf(
        "worked on", "helped with", "responsible for", "assisted", "participated in",
        "handled", "managed", "used", "made", "did", "created a"
    )

    suspend fun analyzeAndRewriteWithAi(
        bulletText: String,
        targetRole: String = "Full Stack Engineer"
    ): BulletAnalysis = withContext(Dispatchers.IO) {
        val baseAnalysis = analyzeAndRewriteBullet(bulletText, targetRole)

        if (!OpenRouterFreeClient.hasValidApiKey()) {
            return@withContext baseAnalysis
        }

        try {
            val systemPrompt = """
                You are a factual resume editor. Rewrite the supplied bullet for clarity only.
                Do not invent or strengthen ownership, seniority, employers, technologies, tools, projects, responsibilities, outcomes, metrics, percentages, scale, uptime, savings or performance.
                Preserve every numeric claim exactly as supplied. Never add numbers or imply a result that is absent.
                If the source has no measured outcome, say that no verified metric was provided. Do not create a placeholder metric.
                Return JSON with a weaknessFlags array and an options array containing at most 3 objects with style and rewrittenText only.
            """.trimIndent()

            val prompt = "Raw bullet: \"$bulletText\"\nTarget Role: \"$targetRole\""
            val aiResponse = OpenRouterFreeClient.generateText(prompt, systemPrompt) ?: return@withContext baseAnalysis

            val cleanJson = aiResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val jsonObj = JSONObject(cleanJson)

            val optionsArray = jsonObj.optJSONArray("options") ?: JSONArray()
            val aiOptions = mutableListOf<BulletRewriteOption>()
            for (i in 0 until minOf(optionsArray.length(), 3)) {
                val opt = optionsArray.getJSONObject(i)
                val rewritten = opt.optString("rewrittenText", "").trim()
                if (rewritten.isNotEmpty() && isGroundedRewrite(bulletText, rewritten)) {
                    aiOptions.add(
                        BulletRewriteOption(
                            id = "opt_ai_${UUID.randomUUID().toString().take(6)}",
                            style = opt.optString("style", "FACT_PRESERVING"),
                            rewrittenText = rewritten,
                            accomplishedX = "Check that the suggestion describes your actual work.",
                            measuredByY = measurementHint(!baseAnalysis.missingMetrics),
                            actionZ = "Action details are limited to the original bullet.",
                            powerVerb = "Not independently assigned",
                            impactScore = 0
                        )
                    )
                }
            }

            if (aiOptions.isNotEmpty()) {
                baseAnalysis.copy(
                    options = aiOptions
                )
            } else {
                baseAnalysis
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            baseAnalysis
        }
    }

    fun analyzeAndRewriteBullet(bulletText: String, targetRole: String = "Full Stack Engineer"): BulletAnalysis {
        val trimmed = ResumeBulletEdit.body(bulletText)
        if (trimmed.isBlank()) {
            return BulletAnalysis("", listOf("Enter a real resume bullet before requesting a rewrite."), true, false, emptyList())
        }
        val lower = trimmed.lowercase()

        val weaknessFlags = mutableListOf<String>()
        var missingMetrics = false
        var passiveVoiceDetected = false

        // Check weak verbs
        if (WEAK_VERB_PATTERNS.any { lower.startsWith(it) || lower.contains(" $it ") }) {
            weaknessFlags.add("Weak/passive action verb detected (e.g. 'worked on', 'helped', 'responsible for')")
            passiveVoiceDetected = true
        }

        val containsMetric = ResumeEvidence.hasMeasurement(trimmed)

        if (!containsMetric) {
            weaknessFlags.add("No measurement detected. Include one only if you measured it.")
            missingMetrics = true
        }

        // Check for missing business impact / outcome
        if (!containsMetric && !lower.contains("resulting in") && !lower.contains("improving") && !lower.contains("reducing") && !lower.contains("enabling") && !lower.contains("achieving")) {
            weaknessFlags.add("Describe what changed and how your work contributed.")
        }

        // Generate a fact-preserving suggestion; missing outcomes are never fabricated.
        val options = generateXYZVariants(trimmed, targetRole, containsMetric)

        return BulletAnalysis(
            originalBullet = trimmed,
            weaknessFlags = weaknessFlags,
            missingMetrics = missingMetrics,
            passiveVoiceDetected = passiveVoiceDetected,
            options = options
        )
    }

    private fun isGroundedRewrite(original: String, rewritten: String): Boolean {
        val source = original.lowercase()
        val output = rewritten.lowercase()
        if ('\n' in rewritten || '\r' in rewritten) return false
        if (!ResumeBulletEdit.preservesNumbers(ResumeBulletEdit.body(original), ResumeBulletEdit.body(rewritten))) return false

        val ungroundedAchievementVerbs = listOf(
            "architected", "optimized", "spearheaded", "scaled", "reduced", "increased",
            "improved", "delivered", "launched", "automated", "migrated", "led", "designed", "engineered", "implemented", "built", "created", "developed", "managed", "maintained", "established", "configured"
        )
        if (ungroundedAchievementVerbs.any { output.contains(it) && !source.contains(it) }) return false

        val technicalTerms = listOf(
            "kotlin", "java", "python", "javascript", "typescript", "react", "node.js", "spring boot",
            "docker", "kubernetes", "aws", "azure", "gcp", "kafka", "redis", "postgresql", "mysql",
            "mongodb", "grpc", "graphql", "firebase", "tensorflow", "pytorch", "github", "gemini",
            "prometheus", "datadog", "terraform", "elasticsearch", "spark"
        )
        return technicalTerms.none { output.contains(it) && !source.contains(it) }
    }

    private fun measurementHint(detected: Boolean) =
        if (detected) "Check the value and unit against your records."
        else "No verified metric supplied. Only add a number you measured."

    private fun generateXYZVariants(original: String, targetRole: String, containsMetric: Boolean): List<BulletRewriteOption> {
        val source = original.trim()
        if (source.isBlank()) return emptyList()
        val normalized = source
        val safeRewrite = when {
            normalized.startsWith("worked on ", ignoreCase = true) -> "Contributed to " + normalized.substringAfter(" ", "").substringAfter(" ", "")
            normalized.startsWith("helped with ", ignoreCase = true) -> "Supported " + normalized.substringAfter(" ", "").substringAfter(" ", "")
            else -> normalized
        }.trim().let { if (it.endsWith(".") || it.endsWith("!") || it.endsWith("?")) it else "$it." }

        return listOf(
            BulletRewriteOption(
                id = "opt_fact_${UUID.randomUUID().toString().take(6)}",
                style = "FACT_PRESERVING",
                rewrittenText = safeRewrite,
                accomplishedX = "Check that the suggestion describes your actual work.",
                measuredByY = measurementHint(containsMetric),
                actionZ = "Tailor to $targetRole only when the original work supports it.",
                powerVerb = "Not independently assigned",
                impactScore = 0
            )
        )
    }
    val SAMPLE_WEAK_BULLETS = listOf(
        "Worked on backend APIs using Kotlin and Spring Boot for user login.",
        "Helped with database optimization and fixed slow queries.",
        "Responsible for building frontend web components in React and TypeScript.",
        "Assisted team with Docker setup and CI/CD pipelines on GitHub.",
        "Managed Redis caching layer to make the application faster."
    )
}

