package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AccountScopedPracticeDataTest {
    @Test
    fun codingChallengeIdsAreStableForOneAccountAndDifferentAcrossAccounts() {
        val first = codingChallengeIdForUser("account-a", "code_1")
        val second = codingChallengeIdForUser("account-b", "code_1")

        assertEquals(first, codingChallengeIdForUser("account-a", "code_1"))
        assertNotEquals(first, second)
    }
}
