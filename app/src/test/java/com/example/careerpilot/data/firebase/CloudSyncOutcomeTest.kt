package com.example.careerpilot.data.firebase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncOutcomeTest {
    @Test
    fun accessDeniedIsNotAnEmptyOrSuccessfulSync() {
        val outcome = CloudSyncOutcome().apply { fail("Profile restore", accessDenied = true) }
        val status = outcome.status("now", restoreAvailable = true)
        assertFalse(status.isSuccess)
        assertTrue(status.syncStatus.startsWith("Cloud sync access denied"))
        assertEquals("Profile restore denied", status.errorMessage)
    }

    @Test
    fun partialSyncPreservesBothCountsAndDirections() {
        val outcome = CloudSyncOutcome().apply {
            uploaded = 2
            downloaded = 1
            fail("Profile upload", accessDenied = true)
            fail("Skill restore")
        }
        val status = outcome.status("now", restoreAvailable = true)
        assertFalse(status.isSuccess)
        assertEquals(2, status.itemsSynced)
        assertEquals(1, status.itemsDownloaded)
        assertTrue(status.syncStatus.startsWith("Cloud sync partial"))
        assertEquals("Profile upload denied, Skill restore failed", status.errorMessage)
    }

    @Test
    fun emptySyncAndDisabledRestoreAreExplicit() {
        val status = CloudSyncOutcome().status("now", restoreAvailable = false)
        assertTrue(status.syncStatus.startsWith("No eligible records were transferred"))
        assertTrue(status.syncStatus.contains("Cloud restore was not available"))
        assertTrue(status.syncStatus.contains("Interview sessions stay on this device"))
        assertTrue(status.syncStatus.contains("Project restore is not supported"))
    }

    @Test
    fun nonPermissionFailureNeverReportsCompletion() {
        val status = CloudSyncOutcome().apply { fail("Skill restore") }.status("now", restoreAvailable = true)
        assertFalse(status.isSuccess)
        assertTrue(status.syncStatus.startsWith("Cloud sync failed"))
    }

    @Test
    fun supportedTransferOnlyReportsItsActualScope() {
        val status = CloudSyncOutcome().apply { uploaded = 1 }.status("now", restoreAvailable = true)
        assertTrue(status.isSuccess)
        assertTrue(status.syncStatus.startsWith("Cloud sync finished for supported data"))
        assertTrue(status.syncStatus.contains("Interview sessions stay on this device"))
    }
}
