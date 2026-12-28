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
    fun followUpSelectionIsStableForTheSameAnswer() {
        val answer = "I would handle cache invalidation and distributed locks."
        val first = ConversationalInterviewEngine.detectFollowUpProbe(answer)
        val second = ConversationalInterviewEngine.detectFollowUpProbe(answer)

        assertEquals(first.id, second.id)
        assertTrue(ConversationalInterviewEngine.PROBING_CATALOG.any { it.id == first.id })
    }

    @Test
    fun unknownAnswerStillSelectsAValidCatalogPromptDeterministically() {
        val first = ConversationalInterviewEngine.detectFollowUpProbe("I would communicate clearly.")
        val second = ConversationalInterviewEngine.detectFollowUpProbe("I would communicate clearly.")

        assertEquals(first.id, second.id)
        assertTrue(first.probeQuestion.isNotBlank())
        assertTrue(first.evaluationCriteria.isNotBlank())
    }
}
