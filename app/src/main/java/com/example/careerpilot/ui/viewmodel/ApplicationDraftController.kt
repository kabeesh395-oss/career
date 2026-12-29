package com.example.careerpilot.ui.viewmodel

import com.example.careerpilot.data.model.JobApplication
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class ApplicationDraftField { Company, Role, Salary, Notes }

internal data class ApplicationJobDraft(
    val id: String,
    val ownerId: String,
    val company: String = "",
    val roleTitle: String = "",
    val salaryOffered: String = "$160,000 - $190,000",
    val notes: String = "",
    val isSaving: Boolean = false
) {
    val isValid: Boolean get() = company.isNotBlank() && roleTitle.isNotBlank()

    fun toApplication(): JobApplication = JobApplication(
        id = id,
        userId = ownerId,
        company = company.trim(),
        roleTitle = roleTitle.trim(),
        stage = "APPLIED",
        location = "San Francisco, CA (Hybrid)",
        salaryOffered = salaryOffered.trim(),
        notes = notes.trim(),
        interviewDate = "Upcoming"
    )
}

/** ViewModel-owned state; all mutations are called by the ViewModel on the main thread. */
internal class ApplicationDraftController(private val currentOwner: () -> String?) {
    private val active = MutableStateFlow<ApplicationJobDraft?>(null)
    val draft = active.asStateFlow()

    fun onOwnerChanged() {
        val existing = active.value ?: return
        if (existing.ownerId != currentOwner()) active.value = null
    }

    fun open(): Boolean {
        onOwnerChanged()
        val owner = currentOwner() ?: return false
        if (active.value?.ownerId != owner) {
            active.value = ApplicationJobDraft(id = "app_${UUID.randomUUID()}", ownerId = owner)
        }
        return true
    }

    fun edit(id: String, field: ApplicationDraftField, text: String) {
        val draft = findOwned(id)?.takeUnless { it.isSaving } ?: return
        active.value = when (field) {
            ApplicationDraftField.Company -> draft.copy(company = text)
            ApplicationDraftField.Role -> draft.copy(roleTitle = text)
            ApplicationDraftField.Salary -> draft.copy(salaryOffered = text)
            ApplicationDraftField.Notes -> draft.copy(notes = text)
        }
    }

    fun dismiss(id: String) {
        if (findOwned(id)?.isSaving == false) active.value = null
    }

    fun beginSave(id: String): ApplicationJobDraft? {
        val draft = findOwned(id)?.takeIf { it.isValid && !it.isSaving } ?: return null
        return draft.copy(isSaving = true).also { active.value = it }
    }

    fun finishSave(submitted: ApplicationJobDraft, succeeded: Boolean): Boolean {
        val current = findOwned(submitted.id) ?: return false
        if (current.ownerId != submitted.ownerId || !current.isSaving) return false
        active.value = if (succeeded) null else current.copy(isSaving = false)
        return true
    }

    private fun findOwned(id: String): ApplicationJobDraft? {
        onOwnerChanged()
        return active.value?.takeIf { it.id == id }
    }
}
