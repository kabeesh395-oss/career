package com.example.careerpilot.ui.viewmodel

import com.example.careerpilot.data.model.AuditScoreSummary
import com.example.careerpilot.data.model.UserProfile

internal data class WorkspaceAuditSummary(val ownerId: String, val summary: AuditScoreSummary)

internal fun visibleAuditSummary(ownerId: String?, cached: WorkspaceAuditSummary?): AuditScoreSummary =
    cached?.takeIf { it.ownerId == ownerId }?.summary ?: AuditScoreSummary()

internal fun visibleAuditProfile(ownerId: String?, cached: UserProfile?): UserProfile? =
    cached?.takeIf { it.id == ownerId }
