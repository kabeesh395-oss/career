package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.*
import java.util.UUID

object JobMatcherEngine {

    private val supportedSkills = listOf(
        "Kotlin", "Java", "JavaScript", "TypeScript", "React", "Node.js", "Python", "Go",
        "Distributed Systems", "Docker", "Kubernetes", "gRPC", "GraphQL", "PostgreSQL",
        "Redis", "Kafka", "CI/CD", "Microservices", "AWS", "GCP", "System Architecture",
        "High Availability", "Testing", "Git", "Android", "Jetpack Compose", "SQL",
        "Machine Learning", "TensorFlow", "PyTorch", "C++", "C#", "Flutter", "Swift",
        "Firebase", "MongoDB", "REST APIs", "Azure", "HTML", "CSS", "Figma", "Excel",
        "Power BI", "Tableau", "Pandas", "NumPy", "Rust", "Spring Boot"
    )

    internal fun extractSkills(text: String): List<String> {
        val corpus = skillEvidenceText(text)
        return supportedSkills.filter { skill ->
            val term = skill.lowercase()
            containsKeyword(corpus, term) || isFuzzySkillMatch(term, corpus)
        }
    }

    val PRESET_JOB_POSTINGS = listOf(
        TargetJobPosting(
            id = "preset_google_l4",
            company = "Google",
            title = "Software Engineer III (L4) - Cloud Platforms",
            level = "Mid-Senior (L4)",
            location = "Mountain View, CA / Remote",
            minYearsExperience = 3.0f,
            requiredKeywords = listOf(
                "Kotlin", "Java", "Go", "Distributed Systems", "gRPC", "Docker", "Kubernetes", "Microservices", "CI/CD", "High Throughput"
            ),
            preferredKeywords = listOf(
                "GCP", "Spanner", "Bigtable", "Terraform", "System Architecture", "Prometheus", "SLO/SLA"
            ),
            fullJobDescription = """
                Google Cloud is hiring a Software Engineer III (L4) to build scalable, fault-tolerant infrastructure and high-throughput APIs.
                
                Minimum Qualifications:
                - BS/MS degree in Computer Science or equivalent practical experience.
                - 3+ years of experience building distributed backend services in Kotlin, Java, or Go.
                - Experience with containerization (Docker, Kubernetes), gRPC, and microservice architectures.
                - Demonstrated expertise in writing unit/integration test suites and CI/CD automation.
                
                Preferred Qualifications:
                - Experience with Google Cloud Platform (GCP), Spanner, Bigtable, or Terraform.
                - Proven ability to optimize p99 latency, design resilient caching layers, and maintain 99.99% SLA.
                - Strong background in system design and data modeling under high concurrency.
            """.trimIndent(),
            isPreset = true
        ),
        TargetJobPosting(
            id = "preset_stripe_backend",
            company = "Stripe",
            title = "Backend Engineer - Payments Infrastructure",
            level = "Senior",
            location = "San Francisco, CA / Remote",
            minYearsExperience = 4.0f,
            requiredKeywords = listOf(
                "Kotlin", "Java", "Ruby", "PostgreSQL", "Idempotency", "Distributed Transactions", "Kafka", "Docker", "API Design", "Unit Testing"
            ),
            preferredKeywords = listOf(
                "Financial Ledger", "Redis", "Zero-Downtime Migration", "AWS", "Rate Limiting", "Circuit Breakers"
            ),
            fullJobDescription = """
                Stripe builds economic infrastructure for the internet. We are looking for Backend Engineers to build mission-critical payment rails that process billions in volume.
                
                Key Responsibilities:
                - Design and implement idempotent APIs with strict zero-loss consistency guarantees.
                - Scale distributed message queues (Kafka) and PostgreSQL databases.
                - Build resilient transaction management with two-phase commits and saga patterns.
                - Drive high test coverage with automated mock simulations and chaos engineering.
            """.trimIndent(),
            isPreset = true
        ),
        TargetJobPosting(
            id = "preset_meta_fullstack",
            company = "Meta",
            title = "Full Stack Engineer - Reality Labs & Web",
            level = "Mid-Level (E4)",
            location = "Menlo Park, CA / Remote",
            minYearsExperience = 2.5f,
            requiredKeywords = listOf(
                "TypeScript", "React", "GraphQL", "Kotlin", "REST APIs", "State Management", "Jest", "Responsive UI", "Web Performance"
            ),
            preferredKeywords = listOf(
                "Relay", "Next.js", "WebSockets", "Modern CSS", "Accessibility (a11y)", "BFF Architecture"
            ),
            fullJobDescription = """
                Meta is seeking a Full Stack Engineer to create responsive, high-performance web and backend applications.
                
                Responsibilities:
                - Build responsive UI with TypeScript, React, and modern state management.
                - Design GraphQL and REST APIs connecting client applications with scalable backend services.
                - Optimize client render cycles, Core Web Vitals, and network bundle sizes.
                - Write end-to-end and component tests with Jest and Cypress.
            """.trimIndent(),
            isPreset = true
        ),
        TargetJobPosting(
            id = "preset_netflix_distributed",
            company = "Netflix",
            title = "Senior Platform Engineer - Edge Routing & Resiliency",
            level = "Senior",
            location = "Los Gatos, CA / Remote",
            minYearsExperience = 5.0f,
            requiredKeywords = listOf(
                "Distributed Systems", "Kotlin", "Java", "Spring Boot", "Kafka", "Redis", "Observability", "Circuit Breakers", "Chaos Engineering", "Docker"
            ),
            preferredKeywords = listOf(
                "Zuul / Envoy", "Prometheus", "Grafana", "Kubernetes", "Multi-region Replication", "High Availability"
            ),
            fullJobDescription = """
                Netflix delivers entertainment to over 260 million members globally. We are looking for a Senior Platform Engineer to build hyper-resilient edge infrastructure.
                
                What You Will Do:
                - Architect edge gateway services handling millions of concurrent video streams.
                - Implement adaptive rate limiting, circuit breaking (Resilience4j/Envoy), and dynamic failover.
                - Integrate observability stacks (Prometheus, OpenTelemetry, Grafana) to monitor p99 latency spikes.
            """.trimIndent(),
            isPreset = true
        )
    )

    fun evaluateJobMatch(
        jobPosting: TargetJobPosting,
        userProfile: UserProfile?,
        skills: List<UserSkill>,
        projects: List<PortfolioProject>,
        latestResume: ResumeAudit?
    ): JobMatchResult {
        // Collect candidate signal corpus
        val candidateCorpus = skillEvidenceText(buildString {
            append(" ")
            // Names, target roles and generated gap advice aren't experience.
            skills.forEach { s ->
                append("${s.skillName} (${s.category}, level ${s.proficiencyLevel}, verified: ${s.verified}) ")
            }
            projects.forEach { p ->
                append("${p.title} ${p.description} ${p.technologies} ${p.skillsTargeted} ")
            }
            if (latestResume != null) {
                append("${latestResume.rawText}")
            }
        })

        // 1. Check Required Keywords
        val matchedRequired = mutableListOf<String>()
        val missingRequired = mutableListOf<String>()
        for (kw in jobPosting.requiredKeywords) {
            val kwLower = kw.lowercase()
            if (containsKeyword(candidateCorpus, kwLower) || isFuzzySkillMatch(kwLower, candidateCorpus)) {
                matchedRequired.add(kw)
            } else {
                missingRequired.add(kw)
            }
        }

        // 2. Check Preferred Keywords
        val matchedPreferred = mutableListOf<String>()
        val missingPreferred = mutableListOf<String>()
        for (kw in jobPosting.preferredKeywords) {
            val kwLower = kw.lowercase()
            if (containsKeyword(candidateCorpus, kwLower) || isFuzzySkillMatch(kwLower, candidateCorpus)) {
                matchedPreferred.add(kw)
            } else {
                missingPreferred.add(kw)
            }
        }

        // 3. Compute Keyword Match Weight
        val totalReq = jobPosting.requiredKeywords.size.coerceAtLeast(1)
        val totalPref = jobPosting.preferredKeywords.size.coerceAtLeast(1)
        val reqRatio = matchedRequired.size.toFloat() / totalReq
        val prefRatio = if (jobPosting.preferredKeywords.isEmpty()) reqRatio else matchedPreferred.size.toFloat() / totalPref

        // 4. Experience delta
        val userExp = userProfile?.experienceYears ?: 0.0f
        val expRatio = if (jobPosting.minYearsExperience > 0f) (userExp / jobPosting.minYearsExperience).coerceIn(0f, 1f) else reqRatio

        // 5. Verified skills boost
        val verifiedCount = skills.count { it.verified }
        val verifiedBonus = (verifiedCount * 2).coerceAtMost(10)

        // 6. Resume presence boost
        val resumeScore = latestResume?.overallScore ?: 0

        // Composite match score: 45% Required Keywords, 20% Preferred, 15% Experience, 10% Verified Bonus, 10% resume text quality
        val rawScore = (reqRatio * 45f) + (prefRatio * 20f) + (expRatio * 15f) + verifiedBonus + ((resumeScore / 100f) * 10f)
        val finalScore = rawScore.toInt().coerceIn(0, 100)

        // Key Gaps
        val keyGaps = mutableListOf<String>()
        if (missingRequired.isNotEmpty()) {
            keyGaps.add("Missing ${missingRequired.size} core required keywords: ${missingRequired.take(3).joinToString(", ")}")
        }
        if (userExp < jobPosting.minYearsExperience) {
            keyGaps.add("Experience gap: You have ${userExp} yrs vs ${jobPosting.minYearsExperience} yrs required")
        }
        if (projects.none { it.liveUrl.isNotBlank() }) {
            keyGaps.add("No live production URL detected in your portfolio for verifiable deployment proof")
        }
        if (skills.none { it.verified }) {
            keyGaps.add("Zero verified skills on record. Link GitHub repositories to prove hard skill proficiency")
        }

        // Resume Improvement Suggestions
        val atsRecommendations = mutableListOf<String>()
        if (missingRequired.isNotEmpty()) {
            atsRecommendations.add("If you have used these skills, give an example of '${missingRequired.take(2).joinToString("', '")}' in your experience section")
        }
        atsRecommendations.add("Highlight measurable scale metrics (e.g. latency reduction %, QPS handled, uptime SLA)")
        if (missingPreferred.isNotEmpty()) {
            atsRecommendations.add("Add a 'Technical Skills' category covering preferred technologies like ${missingPreferred.take(2).joinToString(", ")}")
        }
        atsRecommendations.add("Ensure bullet points follow the Google X-Y-Z formula: 'Accomplished [X] as measured by [Y] by doing [Z]'")

        val fitSummary = when {
            finalScore >= 85 -> "Strong recorded evidence alignment. Your saved skills, projects and resume text contain many of this role's listed terms; this is not a hiring prediction."
            finalScore >= 70 -> "Strong keyword alignment. You satisfy many listed requirements; addressing ${missingRequired.size} missing terms may improve how clearly your resume reflects this role."
            finalScore >= 50 -> "Moderate keyword alignment. Review the missing requirements and add truthful evidence where you have it; this score does not predict screening outcomes."
            else -> "Limited keyword overlap. Review the listed requirements and add truthful evidence where you have it; this indicator does not predict hiring or screening outcomes."
        }

        return JobMatchResult(
            id = "match_${UUID.randomUUID()}",
            jobPostingId = jobPosting.id,
            company = jobPosting.company,
            jobTitle = jobPosting.title,
            matchScore = finalScore,
            matchedKeywords = matchedRequired + matchedPreferred,
            missingRequiredKeywords = missingRequired,
            missingPreferredKeywords = missingPreferred,
            keyGaps = keyGaps,
            atsRecommendations = atsRecommendations,
            fitSummary = fitSummary,
            calculatedAt = System.currentTimeMillis()
        )
    }

    internal fun containsKeyword(corpus: String, keyword: String): Boolean {
        val tokens = keyword.lowercase().trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        val phrasePattern = tokens.joinToString("\\s+") { Regex.escape(it) }
        return Regex("(?<![a-z0-9])$phrasePattern(?![a-z0-9])").containsMatchIn(corpus)
    }

    private fun isFuzzySkillMatch(kw: String, corpus: String): Boolean {
        // Accept explicit aliases only. Generic concepts such as "cloud", "distributed",
        // "cache", "container", "JavaScript", or the substring "ts" are not proof of
        // a specific platform or language and must not inflate keyword alignment.
        return when (kw) {
            "gcp", "google cloud" -> containsKeyword(corpus, "gcp") || containsKeyword(corpus, "google cloud")
            "aws" -> containsKeyword(corpus, "aws") || containsKeyword(corpus, "amazon web services")
            "ci/cd" -> containsKeyword(corpus, "ci/cd") || containsKeyword(corpus, "continuous integration") ||
                containsKeyword(corpus, "continuous delivery") || containsKeyword(corpus, "github actions")
            "microservices" -> containsKeyword(corpus, "microservices") || containsKeyword(corpus, "microservice")
            "grpc" -> containsKeyword(corpus, "grpc") || containsKeyword(corpus, "protobuf")
            "kafka" -> containsKeyword(corpus, "kafka")
            "redis" -> containsKeyword(corpus, "redis")
            "typescript" -> containsKeyword(corpus, "typescript") || containsKeyword(corpus, "ts")
            "docker" -> containsKeyword(corpus, "docker")
            "kubernetes" -> containsKeyword(corpus, "kubernetes") || containsKeyword(corpus, "k8s")
            else -> false
        }
    }
}
