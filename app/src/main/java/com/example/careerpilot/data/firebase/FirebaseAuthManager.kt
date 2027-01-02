package com.example.careerpilot.data.firebase

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

data class AuthUserState(
    val uid: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val isAuthenticated: Boolean = false,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null
)

class FirebaseAuthManager(private val context: Context) {

    private fun getAuthSafe(): FirebaseAuth? {
        return try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseAuth.getInstance()
        } catch (e: Throwable) {
            Log.w("FirebaseAuthManager", "Firebase Auth not available / not configured: ${e.message}")
            null
        }
    }

    private val credentialManager: CredentialManager by lazy {
        CredentialManager.create(context)
    }

    private val attemptGate = AuthOperationGate()
    private val _userState = MutableStateFlow(AuthUserState())
    val userState: StateFlow<AuthUserState> = _userState.asStateFlow()

    init {
        checkCurrentAuth()
        try {
            getAuthSafe()?.addAuthStateListener { firebaseAuth ->
                if (attemptGate.isRevoked() && firebaseAuth.currentUser != null) {
                    // A revoked provider request is not allowed to reopen a signed-out workspace.
                    runCatching { firebaseAuth.signOut() }
                    updateUserState(null)
                } else {
                    updateUserState(firebaseAuth.currentUser)
                }
            }
        } catch (e: Throwable) {
            Log.w("FirebaseAuthManager", "Firebase Auth init note: ${e.message}")
        }
    }

    private fun checkCurrentAuth() {
        try {
            val current = getAuthSafe()?.currentUser
            updateUserState(current)
        } catch (e: Throwable) {
            Log.w("FirebaseAuthManager", "Firebase check auth error: ${e.message}")
            _userState.value = AuthUserState(
                uid = null,
                email = null,
                displayName = null,
                photoUrl = null,
                isAuthenticated = false,
                statusMessage = "Authentication unavailable: ${e.localizedMessage ?: "Service error"}"
            )
        }
    }

    private fun updateUserState(user: FirebaseUser?) {
        if (user != null) {
            _userState.value = AuthUserState(
                uid = user.uid,
                email = user.email,
                displayName = user.displayName ?: user.email?.substringBefore("@") ?: "Career Hub User",
                photoUrl = user.photoUrl?.toString(),
                isAuthenticated = true,
                isSyncing = attemptGate.isBusy(),
                statusMessage = "Authenticated"
            )
        } else {
            _userState.value = AuthUserState(
                uid = null,
                email = null,
                displayName = null,
                photoUrl = null,
                isAuthenticated = false,
                isSyncing = attemptGate.isBusy(),
                statusMessage = "Signed out."
            )
        }
    }

    private suspend fun authenticate(
        status: String,
        action: suspend (FirebaseAuth) -> FirebaseUser?
    ): Result<AuthUserState> {
        val ticket = attemptGate.begin() ?: return Result.failure(IllegalStateException("Authentication is already in progress."))
        _userState.value = _userState.value.copy(isSyncing = true, statusMessage = status)
        var auth: FirebaseAuth? = null
        try {
            val provider = getAuthSafe()
                ?: return Result.failure(IllegalStateException("Firebase Auth is not configured on this device."))
            auth = provider
            val result = action(provider)
            if (!attemptGate.accepts(ticket)) {
                provider.signOut()
                return Result.failure(IllegalStateException("Authentication attempt was cancelled."))
            }
            val current = provider.currentUser
            if (result == null || current == null || current.uid != result.uid) {
                return Result.failure(IllegalStateException("Authentication did not return the active account."))
            }
            updateUserState(current)
            return Result.success(_userState.value.copy(isSyncing = false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FirebaseAuthManager", "Authentication did not complete")
            return Result.failure(e)
        } finally {
            if (!attemptGate.accepts(ticket)) {
                // No newer request can start until this ticket is finished.
                runCatching { auth?.signOut() }
            }
            attemptGate.finish(ticket)
            updateUserState(auth?.currentUser)
        }
    }

    /** Called only after the user explicitly requests a link. Never authenticates the user. */
    suspend fun requestPasswordReset(address: String): String? {
        val email = address.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) return "Enter a valid email address."
        val provider = getAuthSafe() ?: return "Email recovery isn’t configured for this build."
        return try {
            provider.sendPasswordResetEmail(email).await()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "The recovery request couldn’t be completed. Please try again later."
        }
    }

    /** Sign-in succeeds only with a matching, active Firebase account. */
    suspend fun signInWithEmailAndPassword(email: String, pass: String): Result<AuthUserState> {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || pass.isEmpty()) {
            return Result.failure(IllegalArgumentException("Email and password cannot be empty."))
        }
        return authenticate("Authenticating account...") { auth ->
            auth.signInWithEmailAndPassword(trimmedEmail, pass).await().user
        }
    }

    /** Registration uses the real provider and never creates a synthetic signed-in state. */
    suspend fun signUpWithEmailAndPassword(name: String, email: String, pass: String): Result<AuthUserState> {
        val trimmedEmail = email.trim()
        if (name.isBlank() || trimmedEmail.isEmpty() || pass.isEmpty()) {
            return Result.failure(IllegalArgumentException("Name, email and password cannot be empty."))
        }
        return authenticate("Creating Career Hub account...") { auth ->
            auth.createUserWithEmailAndPassword(trimmedEmail, pass).await().user
        }
    }

    /**
     * Google Sign-In using Android Jetpack CredentialManager
     */
    suspend fun signInWithGoogle(webClientId: String? = null, presentationContext: Context = context): Result<AuthUserState> =
        authenticate("Initiating Google Sign-In...") { auth ->
            val serverClientId = webClientId?.takeIf { it.isNotBlank() } ?: run {
                try {
                    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                    if (resId != 0) context.getString(resId) else null
                } catch (_: Exception) {
                    null
                }
            } ?: throw IllegalStateException("Google sign-in is not configured for this build.")
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(true)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result: GetCredentialResponse = credentialManager.getCredential(
                context = presentationContext,
                request = request
            )

            val credential = result.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken

                // Sign in to Firebase Auth with ID token
                val authCredential = GoogleAuthProvider.getCredential(idToken, null)
                auth.signInWithCredential(authCredential).await().user
            } else {
                throw IllegalStateException("Google Sign-In Credential not available.")
            }
        }

    /** Sign out only reports success when no provider account remains. */
    fun signOut(): Result<Unit> {
        attemptGate.revoke()
        val wasAuthenticated = _userState.value.isAuthenticated
        val auth = getAuthSafe()
        return try {
            if (auth == null && wasAuthenticated) {
                updateUserState(null)
                return Result.failure(IllegalStateException("Could not verify account sign-out."))
            }
            auth?.signOut()
            val current = auth?.currentUser
            updateUserState(current)
            if (current == null) Result.success(Unit)
            else Result.failure(IllegalStateException("Account is still signed in."))
        } catch (e: Exception) {
            updateUserState(auth?.currentUser)
            Result.failure(e)
        }
    }

    /** Authorization never falls back to a cached account after provider state is lost. */
    internal fun getAuthenticatedUserId(): String? =
        if (attemptGate.isRevoked()) null
        else runCatching { getAuthSafe()?.currentUser?.uid?.takeIf { it.isNotBlank() } }.getOrNull()

    fun getCurrentUserId(): String? = getAuthenticatedUserId()

    fun isFirebaseConfigured(): Boolean {
        return getAuthSafe() != null
    }
}
