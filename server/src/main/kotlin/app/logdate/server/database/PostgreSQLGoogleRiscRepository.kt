@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.database

import app.logdate.server.auth.GoogleRiscRepository
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.time.Instant
import kotlin.uuid.Uuid

class PostgreSQLGoogleRiscRepository : GoogleRiscRepository {
    override suspend fun claimEvent(
        jti: String,
        eventTypes: List<String>,
        receivedAt: Instant,
        expiresAt: Instant,
    ): Boolean =
        dbQuery {
            GoogleRiscEventsTable.deleteWhere { GoogleRiscEventsTable.expiresAt less receivedAt }
            val inserted =
                GoogleRiscEventsTable.insertIgnore {
                    it[GoogleRiscEventsTable.jti] = jti
                    it[GoogleRiscEventsTable.eventTypes] = eventTypes.joinToString(",")
                    it[GoogleRiscEventsTable.receivedAt] = receivedAt
                    it[GoogleRiscEventsTable.expiresAt] = expiresAt
                }
            inserted.insertedCount > 0
        }

    override suspend fun isGoogleSignInDisabled(googleSub: String): Boolean =
        dbQuery {
            GoogleRiscIdentityStateTable
                .selectAll()
                .where { GoogleRiscIdentityStateTable.googleSub eq googleSub }
                .singleOrNull()
                ?.get(GoogleRiscIdentityStateTable.googleSigninDisabled) == true
        }

    override suspend fun setGoogleSignInDisabled(
        googleSub: String,
        disabled: Boolean,
        reason: String?,
        now: Instant,
    ) {
        dbQuery {
            GoogleRiscIdentityStateTable.upsert(GoogleRiscIdentityStateTable.googleSub) {
                it[GoogleRiscIdentityStateTable.googleSub] = googleSub
                it[GoogleRiscIdentityStateTable.googleSigninDisabled] = disabled
                it[GoogleRiscIdentityStateTable.disabledReason] = if (disabled) reason else null
                it[GoogleRiscIdentityStateTable.disabledAt] = if (disabled) now else null
                it[GoogleRiscIdentityStateTable.updatedAt] = now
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
