@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.auth

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Persistence for Google Cross-Account Protection (RISC) deduplication,
 * disabled Google identity gating, and account-wide session revocation cutoffs.
 */
interface GoogleRiscRepository {
    /**
     * Atomically records [jti] if unseen. Returns true on first delivery, false on duplicate.
     */
    suspend fun claimEvent(
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean

    suspend fun isGoogleSignInDisabled(googleSub: String): Boolean

    suspend fun setGoogleSignInDisabled(
        googleSub: String,
        disabled: Boolean,
        reason: String?,
        now: Instant,
    )

    suspend fun revokeSessionsBefore(
        accountId: Uuid,
        revokedBefore: Instant,
    )

    suspend fun getSessionsRevokedBefore(accountId: Uuid): Instant?
}

class InMemoryGoogleRiscRepository(
    private val clock: () -> Instant = { Clock.System.now() },
) : GoogleRiscRepository {
    private data class IdentityState(
        val disabled: Boolean,
        val reason: String?,
        val updatedAt: Instant,
    )

    private val events = ConcurrentHashMap<String, Instant>()
    private val identityStates = ConcurrentHashMap<String, IdentityState>()
    private val sessionRevocations = ConcurrentHashMap<Uuid, Instant>()

    override suspend fun claimEvent(
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean {
        val now = clock()
        events.entries.removeIf { it.value < now }
        return events.putIfAbsent(jti, expiresAt) == null
    }

    override suspend fun isGoogleSignInDisabled(googleSub: String): Boolean = identityStates[googleSub]?.disabled == true

    override suspend fun setGoogleSignInDisabled(
        googleSub: String,
        disabled: Boolean,
        reason: String?,
        now: Instant,
    ) {
        identityStates[googleSub] =
            IdentityState(
                disabled = disabled,
                reason = if (disabled) reason else null,
                updatedAt = now,
            )
    }

    override suspend fun revokeSessionsBefore(
        accountId: Uuid,
        revokedBefore: Instant,
    ) {
        sessionRevocations.compute(accountId) { _, existing ->
            if (existing == null || revokedBefore > existing) revokedBefore else existing
        }
    }

    override suspend fun getSessionsRevokedBefore(accountId: Uuid): Instant? = sessionRevocations[accountId]
}
