@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.database

import app.logdate.server.auth.SecurityEventRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.time.Instant
import kotlin.uuid.Uuid

class PostgreSQLSecurityEventRepository : SecurityEventRepository {
    override suspend fun claimEvent(
        providerId: String,
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean =
        dbQuery {
            SecurityEventDedupTable.deleteWhere { SecurityEventDedupTable.expiresAt less receivedAt }
            val inserted =
                SecurityEventDedupTable.insertIgnore {
                    it[SecurityEventDedupTable.providerId] = providerId
                    it[SecurityEventDedupTable.jti] = jti
                    it[SecurityEventDedupTable.eventTypes] = eventTypes.joinToString(",")
                    it[SecurityEventDedupTable.receivedAt] = receivedAt
                    it[SecurityEventDedupTable.expiresAt] = expiresAt
                }
            inserted.insertedCount > 0
        }

    override suspend fun isProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
    ): Boolean =
        dbQuery {
            IdentityProviderSecurityStateTable
                .selectAll()
                .where {
                    (IdentityProviderSecurityStateTable.providerId eq providerId) and
                        (IdentityProviderSecurityStateTable.providerSubject eq providerSubject)
                }.singleOrNull()
                ?.get(IdentityProviderSecurityStateTable.signinDisabled) == true
        }

    override suspend fun setProviderIdentityDisabled(
        providerId: String,
        providerSubject: String,
        disabled: Boolean,
        reason: String?,
        now: Instant,
    ) {
        dbQuery {
            IdentityProviderSecurityStateTable.upsert(
                IdentityProviderSecurityStateTable.providerId,
                IdentityProviderSecurityStateTable.providerSubject,
            ) {
                it[IdentityProviderSecurityStateTable.providerId] = providerId
                it[IdentityProviderSecurityStateTable.providerSubject] = providerSubject
                it[IdentityProviderSecurityStateTable.signinDisabled] = disabled
                it[IdentityProviderSecurityStateTable.disabledReason] = if (disabled) reason else null
                it[IdentityProviderSecurityStateTable.disabledAt] = if (disabled) now else null
                it[IdentityProviderSecurityStateTable.updatedAt] = now
            }
        }
    }

    override suspend fun revokeSessionsBefore(
        accountId: Uuid,
        revokedBefore: Instant,
    ) {
        dbQuery {
            val javaId = accountId.toJavaUUID()
            val existing =
                AccountSessionRevocationsTable
                    .selectAll()
                    .where { AccountSessionRevocationsTable.accountId eq javaId }
                    .singleOrNull()
                    ?.get(AccountSessionRevocationsTable.revokedBefore)
            if (existing == null || revokedBefore > existing) {
                AccountSessionRevocationsTable.upsert(AccountSessionRevocationsTable.accountId) {
                    it[AccountSessionRevocationsTable.accountId] = javaId
                    it[AccountSessionRevocationsTable.revokedBefore] = revokedBefore
                    it[AccountSessionRevocationsTable.updatedAt] = revokedBefore
                }
            }
        }
    }

    override suspend fun getSessionsRevokedBefore(accountId: Uuid): Instant? =
        dbQuery {
            AccountSessionRevocationsTable
                .selectAll()
                .where { AccountSessionRevocationsTable.accountId eq accountId.toJavaUUID() }
                .singleOrNull()
                ?.get(AccountSessionRevocationsTable.revokedBefore)
        }
}
