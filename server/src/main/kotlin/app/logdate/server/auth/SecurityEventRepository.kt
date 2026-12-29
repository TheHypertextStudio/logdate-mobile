@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.auth

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Provider-agnostic persistence for RFC 8417 Security Event Token deduplication,
 * external identity sign-in holds, and account-wide session revocation cutoffs.
 */
interface SecurityEventRepository {
    suspend fun claimEvent(
        providerId: String,
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean

    suspend fun isProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
    ): Boolean

    suspend fun setProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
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

class InMemorySecurityEventRepository(
    private val clock: () -> Instant = { Clock.System.now() },
) : SecurityEventRepository {
    private data class IdentityState(
        val disabled: Boolean,
        val reason: String?,
        val updatedAt: Instant,
    )

    private val events = ConcurrentHashMap<Pair<String, String>, Instant>()
    private val identityStates = ConcurrentHashMap<Pair<String, String>, IdentityState>()
    private val sessionRevocations = ConcurrentHashMap<Uuid, Instant>()

    override suspend fun claimEvent(
        providerId: String,
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean {
        val now = clock()
        events.entries.removeIf { it.value < now }
        return events.putIfAbsent(providerId to jti, expiresAt) == null
    }

    override suspend fun isProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
    ): Boolean = identityStates[providerId to providerSubject]?.disabled == true

    override suspend fun setProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
        disabled: Boolean,
        reason: String?,
        now: Instant,
    ) {
        identityStates[providerId to providerSubject] =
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
