package com.example.careerpilot.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApplicationDraftControllerTest {
    @Test
    fun staleDialogCannotCarryTextOrWriteWhenTheOwnerChanges() {
        var owner: String? = "owner-a"
        val controller = ApplicationDraftController { owner }
        assertTrue(controller.open())
        val a = requireNotNull(controller.draft.value)
        controller.edit(a.id, ApplicationDraftField.Company, "Owner A synthetic company")
        controller.edit(a.id, ApplicationDraftField.Role, "Engineer")
        controller.edit(a.id, ApplicationDraftField.Notes, "Owner A synthetic notes")

        owner = "owner-b"
        assertNull(controller.beginSave(a.id))
        assertTrue(controller.open())
        val b = requireNotNull(controller.draft.value)
        assertEquals("owner-b", b.ownerId)
        assertNotEquals(a.id, b.id)
        controller.edit(a.id, ApplicationDraftField.Company, "late action from owner A")
        assertEquals("", controller.draft.value?.company)
        assertEquals("", controller.draft.value?.notes)
    }

    @Test
    fun writeSnapshotBlocksEditsAndLateCompletionCannotCloseTheNextOwnersDraft() {
        var owner: String? = "owner-a"
        val controller = ApplicationDraftController { owner }
        assertTrue(controller.open())
        val a = requireNotNull(controller.draft.value)
        controller.edit(a.id, ApplicationDraftField.Company, "Original company")
        controller.edit(a.id, ApplicationDraftField.Role, "Original role")
        val submitted = requireNotNull(controller.beginSave(a.id))
        controller.edit(a.id, ApplicationDraftField.Company, "late edit")
        controller.dismiss(a.id)
        assertNull(controller.beginSave(a.id))
        assertEquals("Original company", controller.draft.value?.company)
        assertEquals("owner-a", submitted.toApplication().userId)
        assertTrue(controller.draft.value?.isSaving == true)

        owner = "owner-b"
        controller.onOwnerChanged()
        assertTrue(controller.open())
        val b = requireNotNull(controller.draft.value)
        controller.edit(b.id, ApplicationDraftField.Company, "Owner B company")
        assertFalse(controller.finishSave(submitted, succeeded = true))
        assertEquals("Owner B company", controller.draft.value?.company)
        assertEquals(b.id, controller.draft.value?.id)
    }

    @Test
    fun sameOwnerCanRetryWithTheSameIdAndDismissStartsABlankDraft() {
        val controller = ApplicationDraftController { "owner-a" }
        assertTrue(controller.open())
        val a = requireNotNull(controller.draft.value)
        controller.edit(a.id, ApplicationDraftField.Company, "Kept company")
        controller.edit(a.id, ApplicationDraftField.Role, "Kept role")
        val submitted = requireNotNull(controller.beginSave(a.id))
        assertTrue(controller.finishSave(submitted, succeeded = false))
        assertTrue(controller.open())
        assertEquals("Kept company", controller.draft.value?.company)
        assertEquals(a.id, controller.draft.value?.id)
        assertFalse(controller.draft.value?.isSaving ?: true)

        controller.dismiss(a.id)
        assertTrue(controller.open())
        assertNotEquals(a.id, controller.draft.value?.id)
        assertEquals("", controller.draft.value?.company)
    }
}
