package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.remote.freeai.OpenRouterFreeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ParsedResumeData(
    val fullName: String,
    val email: String,
    val location: String,
    val targetRole: String,
    val headline: String,
    val bio: String,
    val education: String,
    val experienceYears: Float,
    val skillsDetected: List<String>,
    val experienceSnippets: List<String>,
    val rawText: String,
    val aiParsed: Boolean = false
)

/** Missing name evidence must not replace an existing profile identity. */
internal fun ParsedResumeData.profileNameOrExisting(existing: String): String =
    fullName.takeIf { it.isNotBlank() && it != "Not detected" } ?: existing

/** A resume can supply missing facts. Existing profile edits and generated prose stay separate. */
internal fun ParsedResumeData.fillMissingProfileFields(saved: UserProfile): UserProfile {
    fun fill(previous: String, found: String): String {
        fun String.hasValue() = isNotBlank() && !equals("Not detected", true) && !equals("Not specified", true)
        return when {
            previous.hasValue() -> previous
            found.hasValue() -> found.trim()
            else -> ""
        }
    }
    return saved.copy(
        fullName = fill(saved.fullName, profileNameOrExisting("")),
        email = fill(saved.email, email),
        targetRole = fill(saved.targetRole, targetRole),
        education = fill(saved.education, education),
        experienceYears = if (saved.experienceYears == 0f && experienceYears.isFinite() && experienceYears > 0f)
            experienceYears else saved.experienceYears
    )
}

data class SamplePdfResume(
    val id: String,
    val fileName: String,
    val title: String,
    val roleCategory: String,
    val fileSizeFormatted: String,
    val pageCount: Int,
    val rawContent: String
)

private val emailRegex = Regex("""(?<![a-zA-Z0-9._%+-])[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9.-]{1,253}\.[a-zA-Z]{2,63}\b""")

// Keep contact addresses in the source, but never count their parts as skills.
// A non-space separator prevents "Machine <email> Learning" becoming a phrase.
internal fun skillEvidenceText(text: String): String = emailRegex.replace(text, "@").lowercase()

object ResumeParser {

    private val KNOWN_TECH_SKILLS = listOf(
        "Kotlin", "Java", "Python", "TypeScript", "JavaScript", "Go", "Rust", "C++", "Swift",
        "Jetpack Compose", "React", "Next.js", "Node.js", "Express", "Spring Boot", "FastAPI",
        "PostgreSQL", "MySQL", "MongoDB", "Redis", "Kafka", "RabbitMQ", "Elasticsearch",
        "Docker", "Kubernetes", "AWS", "GCP", "Azure", "CI/CD", "Terraform",
        "System Design", "Microservices", "REST APIs", "GraphQL", "gRPC", "TDD", "Room", "Coroutines",
        "PyTorch", "TensorFlow", "Scikit-Learn", "Spark", "Airflow", "Hadoop", "KMP", "Coil"
    )

    internal fun supportedSkills(rawText: String, suggestions: List<String> = emptyList()): List<String> {
        val corpus = skillEvidenceText(rawText)
        return (KNOWN_TECH_SKILLS + suggestions.take(64)).asSequence()
            .map { it.trim() }
            .filter { it.length in 1..80 && it.any(Char::isLetter) && '\n' !in it && '\r' !in it }
            .distinctBy { it.lowercase() }
            .filter { JobMatcherEngine.containsKeyword(corpus, it) }
            .toList()
    }

    suspend fun parseResumeWithAi(rawText: String): ParsedResumeData = withContext(Dispatchers.IO) {
        val baseParsed = parseResumeText(rawText)

        if (!OpenRouterFreeClient.hasValidApiKey()) {
            return@withContext baseParsed
        }

        try {
            val systemPrompt = """
                You are a Principal Tech Recruiter and Resume Parser AI.
                Extract structured candidate information from the provided resume text.
                Return ONLY valid JSON matching this schema:
                {
                   "fullName": "Full Name",
                   "email": "email@address.com",
                   "location": "City, State or Remote",
                   "targetRole": "Role Title",
                   "headline": "Impactful professional headline",
                   "bio": "Concise 2-sentence career summary",
                   "education": "Degree & School",
                   "experienceYears": 5.0,
                   "skillsDetected": ["Skill 1", "Skill 2", "Skill 3"]
                }
            """.trimIndent()

            val aiResponse = OpenRouterFreeClient.generateText(rawText, systemPrompt) ?: return@withContext baseParsed
            val cleanJson = aiResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val jsonObj = JSONObject(cleanJson)

            val skillsArray = jsonObj.optJSONArray("skillsDetected") ?: JSONArray()
            val aiSkills = mutableListOf<String>()
            for (i in 0 until minOf(64, skillsArray.length())) {
                aiSkills.add(skillsArray.getString(i))
            }

            baseParsed.copy(
                // Keep identity tied to the actual resume header, not model-generated text.
                location = jsonObj.optString("location", baseParsed.location).ifBlank { baseParsed.location },
                targetRole = jsonObj.optString("targetRole", baseParsed.targetRole).ifBlank { baseParsed.targetRole },
                headline = jsonObj.optString("headline", baseParsed.headline).ifBlank { baseParsed.headline },
                bio = jsonObj.optString("bio", baseParsed.bio).ifBlank { baseParsed.bio },
                education = jsonObj.optString("education", baseParsed.education).ifBlank { baseParsed.education },
                experienceYears = jsonObj.optDouble("experienceYears", baseParsed.experienceYears.toDouble()).toFloat(),
                skillsDetected = supportedSkills(rawText, aiSkills),
                aiParsed = true
            )
        } catch (e: Exception) {
            baseParsed
        }
    }

    fun parseResumeText(rawText: String): ParsedResumeData {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        
        // Candidate names belong in the header; never scan body section headings as names.
        var name = "Not detected"
        val sections = setOf(
            "summary", "professional summary", "career summary", "profile", "objective",
            "career objective", "experience", "work experience", "professional experience",
            "employment history", "skills", "technical skills", "education", "projects",
            "certifications", "achievements", "contact", "contact information"
        )
        val roleWords = setOf("engineer", "developer", "architect", "manager", "analyst",
            "designer", "scientist", "specialist", "consultant", "professional", "student")
        for (candidateLine in lines.take(5)) {
            val cleaned = candidateLine
                .replace("\uFFFD", "")
                .replace(Regex("[*#&\\\\\\[\\]\\$%{}()_]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val heading = cleaned.substringBefore(':').trim().lowercase()
            if (heading in sections) break
            val header = if (heading == "name" || heading == "full name") cleaned.substringAfter(':', "") else cleaned
            val candidateName = header.split(":", "—", " - ", "|", ",").first().trim()
            val words = candidateName.split(" ").filter { it.isNotBlank() }
            if (candidateName.length in 3..60 &&
                candidateName.all { it.isLetter() || it.isWhitespace() || it == '.' || it == '\'' || it == '-' } &&
                words.size in 2..5 &&
                words.none { it.lowercase() in roleWords } &&
                words.all { it.any(Char::isLetter) } &&
                !candidateName.lowercase().contains("resume") &&
                !candidateName.lowercase().contains("curriculum") &&
                !candidateName.lowercase().contains("page")
            ) {
                name = candidateName
                break
            }
        }

        // Extract Email
        val email = emailRegex.find(rawText)?.value ?: "Not detected"

        // Extract Role
        var role = "Not detected"
        val lowerText = skillEvidenceText(rawText)
        fun mentions(word: String) = JobMatcherEngine.containsKeyword(lowerText, word)
        when {
            mentions("mobile") || mentions("android") || mentions("ios") -> role = "Mobile Engineer"
            mentions("backend") || mentions("distributed") -> role = "Backend Engineer"
            mentions("frontend") || mentions("react") -> role = "Frontend Engineer"
            mentions("full stack") || mentions("fullstack") -> role = "Full Stack Engineer"
            mentions("data engineer") || mentions("machine learning") || mentions("ml") || mentions("ai") -> role = "Data & ML Engineer"
            mentions("devops") || mentions("platform") || mentions("infrastructure") -> role = "Platform Engineer"
            mentions("software engineer") || mentions("developer") -> role = "Software Engineer"
        }

        // Extract Education
        var education = "Not detected"
        for (line in lines) {
            val l = skillEvidenceText(line)
            if (l.contains("bachelor") || l.contains("b.s.") || l.contains("b.tech") || l.contains("b.e.") ||
                l.contains("master") || l.contains("m.s.") || l.contains("m.tech") || l.contains("ph.d") ||
                l.contains("university") || l.contains("college") || l.contains("institute") || l.contains("degree") ||
                l.contains("stanford") || JobMatcherEngine.containsKeyword(l, "mit") || l.contains("harvard")) {
                val cleanedEdu = line.replace("\uFFFD", "").replace(Regex("[*#&\\\\\\[\\]\$%{}]"), " ").replace(Regex("\\s+"), " ").trim()
                if (cleanedEdu.length in 5..80 && cleanedEdu.any { it.isLetter() }) {
                    education = cleanedEdu.take(60)
                    break
                }
            }
        }

        // Estimate Experience Years
        var expYears = 0.0f
        val expMatches = Regex("""(\d+(\.\d+)?)\+?\s*(years|yrs)""").find(lowerText)
        if (expMatches != null) {
            expYears = expMatches.groupValues[1].toFloatOrNull() ?: 0.0f
        }

        // Detect Skills (strictly from text)
        val detectedSkills = supportedSkills(rawText)

        // Extract Bullet Snippets
        val experienceSnippets = lines.filter {
            it.startsWith("•") || it.startsWith("-") || it.startsWith("*") || it.startsWith("Architected") || it.startsWith("Optimized") || it.startsWith("Engineered") || it.startsWith("Spearheaded")
        }.take(8)

        val headline = if (role != "Not detected") "$role specializing in modern software development" else "Software Engineering Professional"
        val bio = if (detectedSkills.isNotEmpty()) {
            "Proficient in ${detectedSkills.take(5).joinToString(", ")}. Focused on building reliable, performant systems."
        } else {
            "Career Hub profile with active technical calibration."
        }

        return ParsedResumeData(
            fullName = name,
            email = email,
            location = "Not specified",
            targetRole = role,
            headline = headline,
            bio = bio,
            education = education,
            experienceYears = expYears,
            skillsDetected = detectedSkills.distinct(),
            experienceSnippets = experienceSnippets,
            rawText = rawText
        )
    }

    val SAMPLE_PDF_RESUMES = listOf(
        SamplePdfResume(
            id = "sample_pdf_1",
            fileName = "Jordan_Smith_Senior_Cloud_Systems.pdf",
            title = "Jordan Smith: Staff Cloud Architect",
            roleCategory = "Distributed Systems & Cloud",
            fileSizeFormatted = "184 KB",
            pageCount = 2,
            rawContent = """JORDAN SMITH: Senior Distributed Systems & Cloud Engineer
jordan.smith@cloudcraft.io | github.com/jordansmith | San Francisco, CA

SUMMARY
Senior backend engineer with 5.5 years designing distributed microservices, low-latency Redis caching clusters, and high-throughput Kafka streaming pipelines.

EXPERIENCE
Staff Software Engineer | Apex Data Labs (2022 - Present)
• Architected event-driven microservices processing 60,000+ RPS with 99.99% availability using Kotlin, Go, and Kafka.
• Refactored core PostgreSQL database schemas and sharding strategies, reducing query latency by 48%.
• Automated infrastructure as code with Terraform and Kubernetes, cutting multi-region deploy times from 45 min to 6 min.

SKILLS
Kotlin, Go, Python, PostgreSQL, Redis, Apache Kafka, Docker, Kubernetes, AWS, System Design, Microservices, CI/CD, Terraform, gRPC, Prometheus

EDUCATION
B.S. in Computer Science, University of Washington"""
        ),
        SamplePdfResume(
            id = "sample_pdf_2",
            fileName = "Priya_Patel_Mobile_Architect.pdf",
            title = "Priya Patel: Lead Mobile Platform Engineer",
            roleCategory = "Android & Kotlin Multiplatform",
            fileSizeFormatted = "215 KB",
            pageCount = 2,
            rawContent = """PRIYA PATEL: Lead Android & Mobile Platform Engineer
priya.patel@devmobile.org | linkedin.com/in/priyapatel | Seattle, WA

SUMMARY
Mobile architect with 4+ years spearheading modern Jetpack Compose, Kotlin Multiplatform, and reactive local persistence architectures for 2M+ active mobile users.

EXPERIENCE
Senior Mobile Engineer | StreamPulse Mobile (2021 - Present)
• Engineered Jetpack Compose UI architecture and Room offline-first sync engine, improving cold start times by 35%.
• Implemented end-to-end coroutines and Flow concurrency pipelines with 99.95% crash-free sessions across 1.8M devices.
• Spearheaded mobile CI/CD pipelines with Roborazzi automated screenshot tests and Gradle build caching.

SKILLS
Kotlin, Jetpack Compose, Android SDK, Coroutines, Room, Flow, KMP, Coil, Retrofit, Git, Gradle, Architecture Components, Unit Testing

EDUCATION
M.S. in Software Engineering, Stanford University"""
        ),
        SamplePdfResume(
            id = "sample_pdf_3",
            fileName = "Jordan_Taylor_Principal_ML_Systems.pdf",
            title = "Jordan Taylor: Principal ML Systems Engineer",
            roleCategory = "AI / ML & Infrastructure",
            fileSizeFormatted = "248 KB",
            pageCount = 2,
            rawContent = """JORDAN TAYLOR: Principal Machine Learning & Infrastructure Engineer
jordan.taylor@aimodelcraft.ai | github.com/jordantaylor-ml | New York, NY

SUMMARY
AI/ML systems engineer with 6+ years building real-time embedding inference engines, vector database pipelines, and large-scale model serving architectures.

EXPERIENCE
Principal ML Engineer | NeuralScale AI (2020 - Present)
• Deployed high-throughput LLM model inference gateway serving 150M tokens/day with dynamic batching on Kubernetes.
• Optimized vector similarity search latency across 50M embeddings from 120ms to 8ms using Redis and HNSW index tuning.
• Designed automated continuous evaluation pipelines for production hallucination detection and prompt grounding.

SKILLS
Python, PyTorch, TensorFlow, Docker, Kubernetes, Redis, PostgreSQL, FastAPI, Airflow, Spark, System Design, GCP, CI/CD

EDUCATION
B.S. in Electrical Engineering & Computer Science, UC Berkeley"""
        )
    )

    val SAMPLE_IMPORT_RESUMES = SAMPLE_PDF_RESUMES.map { it.rawContent }
}

