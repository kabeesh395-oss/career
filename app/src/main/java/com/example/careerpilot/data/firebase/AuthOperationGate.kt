package com.example.careerpilot.data.firebase

/** Locally serializes provider attempts. A sign-out revokes in-flight results without opening a race for a new attempt. */
internal class AuthOperationGate {
    private var generation = 0L
    private var active: Long? = null
    private var revoked = false

    @Synchronized fun begin(): Long? {
        if (active != null) return null
        revoked = false
        return (++generation).also { active = it }
    }

    @Synchronized fun accepts(token: Long): Boolean = active == token && !revoked

    @Synchronized fun revoke() {
        if (active != null) revoked = true
    }

    @Synchronized fun isRevoked(): Boolean = revoked

    @Synchronized fun isBusy(): Boolean = active != null && !revoked

    @Synchronized fun finish(token: Long) {
        if (active == token) {
            active = null
            revoked = false
        }
    }
}
