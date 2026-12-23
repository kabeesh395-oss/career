package com.example.careerpilot.ui.viewmodel

import com.example.careerpilot.data.model.AuditScoreSummary
import com.example.careerpilot.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceAuditSummaryTest {
    @Test
    fun ownerSwitchHidesCachedSummaryAndRoleBeforeNewOwnerLoads() {
        val prior = AuditScoreSummary(netAuditScore = 78, hasEvaluatedData = true)
        val summary = WorkspaceAuditSummary("owner-a", prior)
        val role = UserProfile(id = "owner-a", targetRole = "Synthetic private role")
        assertEquals(prior, visibleAuditSummary("owner-a", summary))
        assertEquals(role, visibleAuditProfile("owner-a", role))
        assertNull(visibleAuditSummary("owner-b", summary).netAuditScore)
        assertNull(visibleAuditProfile("owner-b", role))
        assertNull(visibleAuditSummary(null, summary).netAuditScore)
        assertNull(visibleAuditProfile(null, role))
        val next = AuditScoreSummary(netAuditScore = 42, hasEvaluatedData = true)
        assertEquals(next, visibleAuditSummary("owner-b", WorkspaceAuditSummary("owner-b", next)))
    }
}
