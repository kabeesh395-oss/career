package com.example.careerpilot.data.firebase

import org.junit.Assert.*
import org.junit.Test

class AuthOperationGateTest {
    @Test
    fun signOutRevokesAnInFlightAttemptAndBlocksConcurrentRetryUntilItSettles() {
        val gate = AuthOperationGate()
        val first = requireNotNull(gate.begin())
        assertNull(gate.begin())
        assertTrue(gate.accepts(first))
        gate.revoke()
        assertFalse(gate.accepts(first))
        assertTrue(gate.isRevoked())
        assertNull(gate.begin())
        gate.finish(first)
        assertFalse(gate.isRevoked())
        val second = requireNotNull(gate.begin())
        assertNotEquals(first, second)
        assertFalse(gate.accepts(first))
        assertTrue(gate.accepts(second))
    }
}
