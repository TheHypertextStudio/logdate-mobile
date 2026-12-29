@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.beta

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Stored per-account beta feature grant record.
 */
data class AccountBetaGrant(
    val accountId: Uuid,
    val featureKey: String,
    val grantedAt: Instant,
    val grantedBy: String? = null,
    val expiresAt: Instant? = null,
    val revokedAt: Instant? = null,
) {
    fun isActive(now: Instant): Boolean = revokedAt == null && (expiresAt == null || expiresAt > now)
}

/**
 * Persistence boundary for per-account beta feature grants keyed by `(accountId, featureKey)`.
 */
interface AccountBetaGrantRepository {
    suspend fun grant(
        accountId: Uuid,
        featureKey: String,
        grantedBy: String? = null,
        expiresAt: Instant? = null,
        now: Instant = Clock.System.now(),
    ): AccountBetaGrant

    suspend fun revoke(
        accountId: Uuid,
        featureKey: String,
        now: Instant = Clock.System.now(),
    ): Boolean

    suspend fun findGrant(
        accountId: Uuid,
        featureKey: String,
    ): AccountBetaGrant?

    suspend fun listActiveFeatures(
        accountId: Uuid,
        now: Instant = Clock.System.now(),
    ): Set<String>
}

class InMemoryAccountBetaGrantRepository : AccountBetaGrantRepository {
    private val grants = ConcurrentHashMap<Pair<Uuid, String>, AccountBetaGrant>()

    override suspend fun grant(
        accountId: Uuid,
        featureKey: String,
        grantedBy: String?,
        expiresAt: Instant?,
        now: Instant,
    ): AccountBetaGrant {
        val key = AccountBetaFeature.normalize(featureKey)
        val record =
            AccountBetaGrant(
                accountId = accountId,
                featureKey = key,
                grantedAt = now,
                grantedBy = grantedBy?.takeIf(String::isNotBlank),
                expiresAt = expiresAt,
                revokedAt = null,
            )
        grants[accountId to key] = record
        return record
    }

    override suspend fun revoke(
        accountId: Uuid,
        featureKey: String,
        now: Instant,
    ): Boolean {
        val key = AccountBetaFeature.normalize(featureKey)
        var revoked = false
        grants.computeIfPresent(accountId to key) { _, existing ->
            if (existing.revokedAt == null) {
                revoked = true
                existing.copy(revokedAt = now)
            } else {
                existing
            }
        }
        return revoked
    }

    override suspend fun findGrant(
        accountId: Uuid,
        featureKey: String,
    ): AccountBetaGrant? {
        val key = AccountBetaFeature.normalize(featureKey)
        return grants[accountId to key]
    }

    override suspend fun listActiveFeatures(
        accountId: Uuid,
        now: Instant,
    ): Set<String> =
        grants.values
            .asSequence()
            .filter { it.accountId == accountId && it.isActive(now) }
            .mapTo(sortedSetOf(), AccountBetaGrant::featureKey)
}
