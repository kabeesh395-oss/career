package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.ConversationMessage
import com.example.careerpilot.data.model.InterviewSession
import com.example.careerpilot.data.model.ProbingChallenge
import com.example.careerpilot.data.remote.freeai.OpenRouterFreeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

// Match whole terms in both interview modes. Count grammatical variants once
// per concept, without treating "clock" as "lock" or "slow" as "SLO".
internal class InterviewTerms(answer: String) {
    private val text = skillEvidenceText(answer)

    fun mentions(term: String): Boolean =
        JobMatcherEngine.containsKeyword(text, term) ||
            variants[term]?.any { JobMatcherEngine.containsKeyword(text, it) } == true

    private companion object {
        val variants = mapOf(
            "api" to listOf("apis"),
            "payment" to listOf("payments"),
            "database" to listOf("databases"),
            "cache" to listOf("caches", "cached", "caching"),
            "lock" to listOf("locks", "locking", "locked"),
            "index" to listOf("indexes", "indices", "indexing", "indexed"),
            "postgres" to listOf("postgresql"),
            "partition" to listOf("partitions", "partitioning", "partitioned"),
            "circuit breaker" to listOf("circuit breakers"),
            "retry" to listOf("retries", "retrying"),
            "sla" to listOf("slas"),
            "slo" to listOf("slos")
        )
    }
}

object ConversationalInterviewEngine {
    // The opening answer triggers one follow-up. Its reply is final, even offline.
    private const val QUESTION_COUNT = 2
    private const val SESSION_SUMMARY = "Conversational interview practice session."

    internal fun newSession(roleTarget: String, difficulty: String) = InterviewSession(
        id = "session_${UUID.randomUUID()}",
        roleTarget = roleTarget,
        difficulty = difficulty,
        totalQuestions = QUESTION_COUNT,
        feedbackSummary = SESSION_SUMMARY
    )

    // Older conversational sessions inherited the four-question default. Correct
    // their label only, without rewriting saved answers or other interview types.
    internal fun historyQuestionCount(session: InterviewSession): Int =
        if (session.totalQuestions == 4 && session.feedbackSummary == SESSION_SUMMARY &&
            session.completedQuestions in 0..QUESTION_COUNT
        ) QUESTION_COUNT else session.totalQuestions

    val PROBING_CATALOG = listOf(
        ProbingChallenge(
            id = "probe_cache_stampede",
            category = "Cache Consistency & Concurrency",
            triggerPhrase = "cache",
            probeQuestion = "You mentioned introducing a caching layer. What happens when a popular cache key expires during a surge of 50,000 requests/sec (Cache Stampede), and how would your design prevent database saturation?",
            evaluationCriteria = "Candidate should mention Mutex/Distributed locks, probabilistic early expiration (XFetch algorithm), or background asynchronous refresh.",
            sampleIdealAnswer = "To prevent cache stampedes, I implement distributed locking (e.g. Redlock) so only one worker thread regenerates the cache key while others wait or serve slightly stale data (stale-while-revalidate)."
        ),
        ProbingChallenge(
            id = "probe_idempotency_failures",
            category = "Distributed Transactions & Resilience",
            triggerPhrase = "payment",
            probeQuestion = "In your payment and order processing flow, what happens if the network drops right after the payment gateway charges the customer but before your database commits? How do you guarantee exact-once settlement idempotency?",
            evaluationCriteria = "Candidate should address Idempotency keys, transactional outbox pattern, and two-phase reconciliation / webhook callbacks.",
            sampleIdealAnswer = "Every client request includes a unique UUID Idempotency-Key. We insert a pending payment record atomically. If a network failure occurs, the client retries with the same key, and we query the gateway state rather than re-charging."
        ),
        ProbingChallenge(
            id = "probe_db_partition_sharding",
            category = "Database Performance & Scale",
            triggerPhrase = "database",
            probeQuestion = "As your user table grows past 100 million records, single-node query indexing degrades. How would you choose a partition/sharding key, and how will your system handle cross-shard queries and joins?",
            evaluationCriteria = "Candidate should discuss hash vs range sharding, choosing tenant/user_id as shard key, and eliminating cross-shard joins via read replicas or denormalization.",
            sampleIdealAnswer = "I shard by consistent hash of `user_id` or `tenant_id` to ensure related entities reside on the same shard. Cross-shard joins are avoided by denormalizing read views into search clusters like Elasticsearch."
        ),
        ProbingChallenge(
            id = "probe_eventual_consistency",
            category = "Event-Driven Architecture",
            triggerPhrase = "kafka",
            probeQuestion = "When utilizing Kafka message streams to update downstream analytics and inventory services asynchronously, how do you handle out-of-order event arrivals and consumer lag during worker crashes?",
            evaluationCriteria = "Candidate should mention partition keys for order preservation, event versioning / vector clocks, and dead-letter queues with offset replay.",
            sampleIdealAnswer = "We use the business entity ID as the Kafka partition key to ensure per-entity FIFO ordering, pair events with monotonically increasing sequence numbers, and route unparseable messages to a Dead Letter Queue (DLQ)."
        ),
        ProbingChallenge(
            id = "probe_rate_limiting_spikes",
            category = "API Gateway & Security",
            triggerPhrase = "api",
            probeQuestion = "If malicious actors launch a distributed credential-stuffing attack on your login endpoint, what rate-limiting algorithm would you implement at the API Gateway, and how is state shared across multi-region gateway instances?",
            evaluationCriteria = "Candidate should explain Token Bucket or Leaky Bucket algorithms, Redis Sliding Window log, and geographic rate limits.",
            sampleIdealAnswer = "I implement a Sliding Window Counter algorithm backed by a Redis cluster with local memory caching for sub-millisecond lookups, applying adaptive IP + IP subnet + account fingerprint rate limiting."
        )
    )

    private val generalProbe = ProbingChallenge(
        id = "probe_design_tradeoffs",
        category = "Design trade-offs",
        triggerPhrase = "trade-offs",
        probeQuestion = "Which part of your approach would you test first, and what result would make you change it?",
        evaluationCriteria = "Describe a failure case, a measurable outcome and an alternative.",
        sampleIdealAnswer = "I would replay peak traffic and compare response times. If latency rises above the target, I would test a simpler design."
    )

    fun detectFollowUpProbe(userAnswer: String): ProbingChallenge =
        selectProbe(InterviewTerms(userAnswer))

    private fun selectProbe(terms: InterviewTerms): ProbingChallenge =
        PROBING_CATALOG.firstOrNull { terms.mentions(it.triggerPhrase) }
            ?: PROBING_CATALOG.firstOrNull { terms.mentions(it.category) }
            ?: generalProbe

    suspend fun evaluateAnswerAndGenerateResponseWithAi(
        currentQuestion: String,
        userAnswer: String,
        isFollowUp: Boolean = false
    ): Pair<ConversationMessage, Int> = withContext(Dispatchers.IO) {
        val offlineFallback = evaluateAnswerAndGenerateResponse(currentQuestion, userAnswer, isFollowUp)

        if (!OpenRouterFreeClient.hasValidApiKey()) {
            return@withContext offlineFallback
        }

        try {
            val systemPrompt = """
                You are a Principal Software Engineering Bar Raiser conducting an elite technical interview.
                Evaluate the candidate's answer for technical accuracy, distributed systems trade-offs, and scalability depth.
                ${if (!isFollowUp) "Generate an intelligent follow-up probing question drilling into potential failure modes or scale limits in their design." else "Provide a final grade (0-100) and actionable architectural feedback on their response to the follow-up probe."}
                
                Return ONLY valid JSON matching this schema:
                {
                   "score": 88,
                   "feedbackSnippet": "Strong breakdown of lock contention...",
                   "aiMessage": "Detailed response or follow-up question here"
                }
            """.trimIndent()

            val prompt = """
                Original Interview Question: "$currentQuestion"
                Candidate's Answer: "$userAnswer"
                Is Follow-Up Round: $isFollowUp
            """.trimIndent()

            val rawResponse = OpenRouterFreeClient.generateText(prompt, systemPrompt) ?: return@withContext offlineFallback
            val cleanJson = rawResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val json = JSONObject(cleanJson)

            val score = json.optInt("score", offlineFallback.second).coerceIn(30, 100)
            val feedback = json.optString("feedbackSnippet", offlineFallback.first.feedbackSnippet)
            val aiMessage = json.optString("aiMessage", offlineFallback.first.content)

            val message = ConversationMessage(
                id = "msg_${UUID.randomUUID().toString().take(6)}",
                sender = "AI",
                content = aiMessage,
                timestamp = System.currentTimeMillis(),
                isProbingQuestion = !isFollowUp,
                feedbackSnippet = feedback
            )

            Pair(message, score)
        } catch (e: Exception) {
            offlineFallback
        }
    }

    fun evaluateAnswerAndGenerateResponse(
        currentQuestion: String,
        userAnswer: String,
        isFollowUp: Boolean = false
    ): Pair<ConversationMessage, Int> {
        val terms = InterviewTerms(userAnswer)
        var score = 65

        // Scoring heuristics
        val technicalTerms = listOf(
            "latency", "throughput", "concurrency", "lock", "redis", "kafka", "postgres",
            "index", "p99", "sla", "slo", "idempotent", "distributed", "partition", "sharding",
            "cache", "asynchronous", "circuit breaker", "retry", "backoff", "dead letter"
        )
        val matchedTerms = technicalTerms.count(terms::mentions)
        score += (matchedTerms * 4).coerceAtMost(25)

        val wordCount = userAnswer.split(Regex("""\s+""")).filter { it.isNotBlank() }.size
        if (wordCount > 60) score += 10
        else if (wordCount < 20) score -= 15

        val finalScore = score.coerceIn(35, 98)

        val feedbackSnippet = buildString {
            append("Offline practice heuristic — not an AI evaluation or expert assessment. ")
            append("It detected $matchedTerms listed technical terms across $wordCount words. ")
            when {
                wordCount < 20 -> append("Consider explaining the approach, trade-offs and failure handling in more detail.")
                matchedTerms == 0 -> append("Consider naming the concrete mechanisms, constraints and failure cases relevant to the question.")
                else -> append("Review technical correctness and completeness yourself; keyword presence does not establish answer quality.")
            }
        }

        val aiContent = if (!isFollowUp) {
            val probe = selectProbe(terms)
            """
                Follow-up practice challenge:
                
                **Follow-Up Challenge**: ${probe.probeQuestion}
                
                *(Practice topic: ${probe.category}. This is a fixed offline practice question.)*
            """.trimIndent()
        } else {
            """
                Practice round complete.
                
                • **Offline practice estimate**: $finalScore / 100
                • **Method**: deterministic keyword and answer-length heuristic, not an expert or AI grade
                • **Feedback**: $feedbackSnippet
                
                Use this only as a practice prompt. It does not verify technical correctness.
            """.trimIndent()
        }

        val message = ConversationMessage(
            id = "msg_${UUID.randomUUID().toString().take(6)}",
            sender = "AI",
            content = aiContent,
            timestamp = System.currentTimeMillis(),
            isProbingQuestion = !isFollowUp,
            feedbackSnippet = feedbackSnippet
        )

        return Pair(message, finalScore)
    }
}

