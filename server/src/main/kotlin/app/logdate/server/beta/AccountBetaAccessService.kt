@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.beta

import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Centralized gate for account-level beta feature access.
 *
 * Every check evaluates only the target account's active grants and never leaks grants belonging
 * to other accounts.
 */
class AccountBetaAccessService(
    private val repository: AccountBetaGrantRepository,
    private val clock: Clock = Clock.System,
) {
    suspend fun hasAccess(
        accountId: Uuid,
        featureKey: String,
    ): Boolean {
        val normalized = AccountBetaFeature.normalize(featureKey)
        val grant = repository.findGrant(accountId, normalized) ?: return false
        return grant.isActive(clock.now())
    }

    suspend fun activeFeaturesFor(accountId: Uuid): List<String> =
        repository
            .listActiveFeatures(accountId, clock.now())
            .sorted()

    suspend fun grant(
        accountId: Uuid,
        featureKey: String,
        grantedBy: String? = null,
        expiresAt: Instant? = null,
    ): AccountBetaGrant =
        repository.grant(
            accountId = accountId,
            featureKey = featureKey,
            grantedBy = grantedBy,
            expiresAt = expiresAt,
            now = clock.now(),
        )

    suspend fun revoke(
        accountId: Uuid,
        featureKey: String,
    ): Boolean =
        repository.revoke(
            accountId = accountId,
            featureKey = featureKey,
            now = clock.now(),
        )

    suspend fun isPlcPublicationAllowed(
        accountId: Uuid,
        serverEnabled: Boolean,
    ): Boolean = serverEnabled && hasAccess(accountId, AccountBetaFeature.ATPROTO_PLC_PUBLICATION)

    suspend fun isExternalPdsAllowed(
        accountId: Uuid,
        serverEnabled: Boolean,
    ): Boolean = serverEnabled && hasAccess(accountId, AccountBetaFeature.ATPROTO_EXTERNAL_PDS)

    suspend fun isSpacesV2Allowed(
        accountId: Uuid,
        serverEnabled: Boolean,
    ): Boolean = serverEnabled && hasAccess(accountId, AccountBetaFeature.ATPROTO_SPACES_V2)

    suspend fun isBlueskyMigrationAllowed(
        accountId: Uuid,
        serverEnabled: Boolean,
    ): Boolean = serverEnabled && hasAccess(accountId, AccountBetaFeature.ATPROTO_ACCOUNT_MIGRATION)
}
