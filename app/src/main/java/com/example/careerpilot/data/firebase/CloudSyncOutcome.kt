package com.example.careerpilot.data.firebase

data class CloudSyncStatus(
    val isSyncing: Boolean = false,
    val lastSyncTimestamp: String = "Never",
    val itemsSynced: Int = 0,
    val itemsDownloaded: Int = 0,
    val syncStatus: String = "Ready for Firestore cloud sync",
    val isSuccess: Boolean = true,
    val errorMessage: String? = null
)

internal class CloudSyncOutcome {
    var uploaded = 0
    var downloaded = 0
    private val failures = linkedSetOf<String>()
    private var denied = false

    fun fail(operation: String, accessDenied: Boolean = false) {
        failures += if (accessDenied) "$operation denied" else "$operation failed"
        denied = denied || accessDenied
    }

    fun status(timestamp: String, restoreAvailable: Boolean): CloudSyncStatus {
        val transfers = "$uploaded uploaded, $downloaded restored"
        val summary = when {
            failures.isNotEmpty() && (uploaded > 0 || downloaded > 0) -> "Cloud sync partial: $transfers"
            failures.isNotEmpty() && denied -> "Cloud sync access denied: $transfers"
            failures.isNotEmpty() -> "Cloud sync failed: $transfers"
            uploaded == 0 && downloaded == 0 -> "No eligible records were transferred"
            else -> "Cloud sync finished for supported data: $transfers"
        }
        val details = failures.joinToString(", ").takeIf { it.isNotEmpty() }
        val limitations = buildString {
            if (!restoreAvailable) append(" Cloud restore was not available for this run.")
            append(" Interview sessions stay on this device. Project restore is not supported.")
        }
        return CloudSyncStatus(
            lastSyncTimestamp = timestamp,
            itemsSynced = uploaded,
            itemsDownloaded = downloaded,
            syncStatus = summary + (details?.let { " ($it)." } ?: ".") + limitations,
            isSuccess = failures.isEmpty(),
            errorMessage = details
        )
    }
}
