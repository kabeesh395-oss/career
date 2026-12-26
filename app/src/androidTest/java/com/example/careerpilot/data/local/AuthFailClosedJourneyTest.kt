package com.example.careerpilot.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.careerpilot.data.firebase.FirebaseAuthManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthFailClosedJourneyTest {
    @Test
    fun unconfiguredProviderNeverAuthenticatesAndClearsBusyState() = runBlocking<Unit> {
        val manager = FirebaseAuthManager(ApplicationProvider.getApplicationContext<Context>())
        assumeFalse("This test must not invoke a configured Firebase provider", manager.isFirebaseConfigured())
        assertTrue(manager.signInWithEmailAndPassword("synthetic@example.test", "Synthetic123").isFailure)
        assertFalse(manager.userState.value.isAuthenticated)
        assertFalse(manager.userState.value.isSyncing)
        assertNull(manager.getCurrentUserId())
        assertTrue(manager.signUpWithEmailAndPassword("QA", "synthetic@example.test", "Synthetic123").isFailure)
        assertFalse(manager.userState.value.isSyncing)
        assertNotNull(manager.requestPasswordReset("synthetic@example.test"))
        assertNotNull(manager.requestPasswordReset("invalid"))
        assertTrue(manager.signInWithGoogle().isFailure)
        assertFalse(manager.userState.value.isAuthenticated)
        assertFalse(manager.userState.value.isSyncing)
        assertNull(manager.getCurrentUserId())
    }
}
