package com.example.careerpilot.data.firebase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncOwnerTest {
    @Test
    fun switchedAccountCannotBecomeDestinationForAnExistingBatch() {
        var activeUid: String? = "owner-a"
        val owner = requireNotNull(CloudSyncOwner.capture { activeUid })
        val destinations = mutableListOf<String>()
        val upload = { destinations.add(owner.requireCurrentUid()) }

        upload()
        activeUid = "owner-b"
        assertThrows(CloudSyncAccountChangedException::class.java) { upload() }
        assertEquals(listOf("owner-a"), destinations)
    }

    @Test
    fun newlySignedInAccountCannotSendAnEarlierOwnersSnapshot() {
        val owner = requireNotNull(CloudSyncOwner.capture { "owner-b" })
        assertTrue(owner.owns("owner-b"))
        assertFalse(owner.owns("owner-a"))
        assertFalse(owner.owns("careerhub_device_local_v1"))
    }

    @Test
    fun captureAndContinuationRequireAuthentication() {
        var activeUid: String? = null
        assertNull(CloudSyncOwner.capture { activeUid })
        activeUid = "owner-a"
        val owner = requireNotNull(CloudSyncOwner.capture { activeUid })
        activeUid = null
        assertThrows(CloudSyncAccountChangedException::class.java) { owner.requireCurrentUid() }
    }
}
