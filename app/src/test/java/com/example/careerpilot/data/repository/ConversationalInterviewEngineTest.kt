package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationalInterviewEngineTest {
    @Test
    fun onlyTwoTurnPracticeGetsTheCorrectedHistoryTotal() {
        val session = ConversationalInterviewEngine.newSession("Android Engineer", "Junior")
        assertEquals(2, session.totalQuestions)
        assertEquals(0, session.completedQuestions)
        val old = session.copy(totalQuestions = 4, completedQuestions = 1)
        assertEquals(2, ConversationalInterviewEngine.historyQuestionCount(old))
        assertEquals(2, ConversationalInterviewEngine.historyQuestionCount(
            old.copy(completedQuestions = 2, status = "completed")
        ))
        assertEquals(4, ConversationalInterviewEngine.historyQuestionCount(old.copy(feedbackSummary = "Standard interview")))
        assertEquals(4, ConversationalInterviewEngine.historyQuestionCount(old.copy(completedQuestions = 3)))
    }

    @Test
    fun offlineEvaluationDisclosesHeuristicAndDoesNotClaimExpertJudgment() {
        val (message, score) = ConversationalInterviewEngine.evaluateAnswerAndGenerateResponse(
            currentQuestion = "How would you design a reliable service?",
            userAnswer = "I would use Redis caching and monitor latency with an SLO.",
            isFollowUp = true
        )

        assertTrue(score in 35..98)
        assertTrue(message.feedbackSnippet.orEmpty().contains("Offline practice heuristic"))
        assertTrue(message.feedbackSnippet.orEmpty().contains("not an AI evaluation or expert assessment"))
        assertTrue(message.content.contains("Offline practice estimate"))
        assertTrue(message.content.contains("does not verify technical correctness"))
    }

    @Test
    fun wholeTopicsWinOverCategoryPrefixes() {
        fun topic(answer: String) = ConversationalInterviewEngine.detectFollowUpProbe(answer).triggerPhrase
        assertEquals("database", topic("I use a distributed database."))
        assertEquals("kafka", topic("Distributed Kafka consumers"))
        assertEquals("payment", topic("Retry failed payments"))
        assertEquals("api", topic("Two public APIs."))
        assertEquals("cache", topic("Caching popular reads"))
        assertEquals("kafka", topic("Regarding Event-Driven Architecture, we address this by..."))
        assertEquals("trade-offs", topic("We work rapidly."))
        assertEquals("trade-offs", topic("Contact cache@api.example"))
    }

    @Test
    fun wholeTermFeedbackKeepsVariantsAndRejectsUnrelatedWords() {
        fun feedback(answer: String) = ConversationalInterviewEngine
            .evaluateAnswerAndGenerateResponse("How would you test it?", answer, true)
            .first.feedbackSnippet.orEmpty()
        assertTrue(feedback("The clock is slow. I sent a Slack message.").contains("detected 0 listed"))
        assertTrue(feedback("A lock, locks, locking, PostgreSQL and circuit\n breakers.").contains("detected 3 listed"))
        assertTrue(feedback("SLO, SLA, and P99.").contains("detected 3 listed"))
    }

    @Test
    fun followUpSelectionIsStableForTheSameAnswer() {
        val answer = "I would handle cache invalidation and distributed locks."
        val first = ConversationalInterviewEngine.detectFollowUpProbe(answer)
        val second = ConversationalInterviewEngine.detectFollowUpProbe(answer)

        assertEquals(first.id, second.id)
        assertTrue(ConversationalInterviewEngine.PROBING_CATALOG.any { it.id == first.id })
    }

    @Test
    fun unknownAnswerUsesStableGeneralPracticeQuestion() {
        val first = ConversationalInterviewEngine.detectFollowUpProbe("I would communicate clearly.")
        val second = ConversationalInterviewEngine.detectFollowUpProbe("I would communicate clearly.")

        assertEquals(first.id, second.id)
        assertEquals("Design trade-offs", first.category)
        assertTrue(first.probeQuestion.isNotBlank())
        assertTrue(first.evaluationCriteria.isNotBlank())
    }
}
