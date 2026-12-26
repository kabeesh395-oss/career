package com.example.careerpilot.data.firebase

import org.junit.Assert.*
import org.junit.Test

class CloudProfileReadinessTest {
    @Test
    fun absenceNeverBecomesAnInventedScoreAndMalformedCloudNumbersAreIgnored() {
        assertNull(cloudReadinessScore(null, 70))
        assertEquals(25, cloudReadinessScore(25L, null))
        assertNull(cloudReadinessScore(117L, null))
        assertEquals(38, cloudReadinessScore("bad", 38))
        assertNull(cloudReadinessScore(-2L, null))
    }
}
