@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.database

import app.logdate.server.beta.AccountBetaFeature
import app.logdate.server.beta.AccountBetaGrant
import app.logdate.server.beta.AccountBetaGrantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Timestamp
import javax.sql.DataSource
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class PostgreSQLAccountBetaGrantRepository(
    private val source: DataSource = requireNotNull(DatabaseConfig.initializedDataSource) { "Database is not initialized" },
) : AccountBetaGrantRepository {
    override suspend fun grant(
        accountId: Uuid,
        featureKey: String,
        grantedBy: String?,
        expiresAt: Instant?,
        now: Instant,
    ): AccountBetaGrant =
        withContext(Dispatchers.IO) {
            val normalizedKey = AccountBetaFeature.normalize(featureKey)
            val normalizedGrantedBy = grantedBy?.trim()?.takeIf(String::isNotEmpty)?.take(128)
            source.connection.use { connection ->
                connection.autoCommit = true
                connection
                    .prepareStatement(
                        """
                        INSERT INTO account_beta_grants (account_id, feature_key, granted_at, granted_by, expires_at, revoked_at)
                        VALUES (?::uuid, ?, ?, ?, ?, NULL)
                        ON CONFLICT (account_id, feature_key) DO UPDATE
                        SET granted_at = EXCLUDED.granted_at,
                            granted_by = EXCLUDED.granted_by,
                            expires_at = EXCLUDED.expires_at,
                            revoked_at = NULL
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.setString(2, normalizedKey)
                        statement.setTimestamp(3, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        statement.setString(4, normalizedGrantedBy)
                        if (expiresAt != null) {
                            statement.setTimestamp(5, Timestamp.from(java.time.Instant.ofEpochMilli(expiresAt.toEpochMilliseconds())))
                        } else {
                            statement.setNull(5, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                        }
                        statement.executeUpdate()
                    }
            }
            AccountBetaGrant(
                accountId = accountId,
                featureKey = normalizedKey,
                grantedAt = now,
                grantedBy = normalizedGrantedBy,
                expiresAt = expiresAt,
                revokedAt = null,
            )
        }

    override suspend fun revoke(
        accountId: Uuid,
        featureKey: String,
        now: Instant,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val normalizedKey = AccountBetaFeature.normalize(featureKey)
            source.connection.use { connection ->
                connection.autoCommit = true
                connection
                    .prepareStatement(
                        """
                        UPDATE account_beta_grants
                        SET revoked_at = ?
                        WHERE account_id = ?::uuid AND feature_key = ? AND revoked_at IS NULL
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setTimestamp(1, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        statement.setString(2, accountId.toString())
                        statement.setString(3, normalizedKey)
                        statement.executeUpdate() == 1
                    }
            }
        }

    override suspend fun findGrant(
        accountId: Uuid,
        featureKey: String,
    ): AccountBetaGrant? =
        withContext(Dispatchers.IO) {
            val normalizedKey = AccountBetaFeature.normalize(featureKey)
            source.connection.use { connection ->
                connection
                    .prepareStatement(
                        """
                        SELECT account_id, feature_key, granted_at, granted_by, expires_at, revoked_at
                        FROM account_beta_grants
                        WHERE account_id = ?::uuid AND feature_key = ?
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.setString(2, normalizedKey)
                        statement.executeQuery().use { rows ->
                            if (!rows.next()) return@withContext null
                            AccountBetaGrant(
                                accountId = Uuid.parse(rows.getString("account_id")),
                                featureKey = rows.getString("feature_key"),
                                grantedAt = Instant.fromEpochMilliseconds(rows.getTimestamp("granted_at").time),
                                grantedBy = rows.getString("granted_by"),
                                expiresAt = rows.getTimestamp("expires_at")?.let { Instant.fromEpochMilliseconds(it.time) },
                                revokedAt = rows.getTimestamp("revoked_at")?.let { Instant.fromEpochMilliseconds(it.time) },
                            )
                        }
                    }
            }
        }

    override suspend fun listActiveFeatures(
        accountId: Uuid,
        now: Instant,
    ): Set<String> =
        withContext(Dispatchers.IO) {
            source.connection.use { connection ->
                connection
                    .prepareStatement(
                        """
                        SELECT feature_key
                        FROM account_beta_grants
                        WHERE account_id = ?::uuid
                          AND revoked_at IS NULL
                          AND (expires_at IS NULL OR expires_at > ?)
                        ORDER BY feature_key ASC
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.setTimestamp(2, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        statement.executeQuery().use { rows ->
                            buildSet {
                                while (rows.next()) {
                                    add(rows.getString("feature_key"))
                                }
                            }
                        }
                    }
            }
        }
}
