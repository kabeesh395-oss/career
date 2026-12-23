package com.example.careerpilot.data.firebase

internal class CloudSyncAccountChangedException : IllegalStateException("Cloud sync stopped because the signed-in account changed.")

internal class CloudSyncOwner private constructor(
    private val expectedUid: String,
    private val authenticatedUid: () -> String?
) {
    fun requireCurrentUid(): String {
        if (authenticatedUid() != expectedUid) throw CloudSyncAccountChangedException()
        return expectedUid
    }

    fun owns(ownerUid: String): Boolean = expectedUid == ownerUid

    companion object {
        fun capture(authenticatedUid: () -> String?): CloudSyncOwner? =
            authenticatedUid()?.let { CloudSyncOwner(it, authenticatedUid) }
    }
}
