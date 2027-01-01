@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.database

import app.logdate.server.atproto.AtprotoMigrationState
import app.logdate.server.atproto.AtprotoMigrationStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Timestamp
import javax.sql.DataSource
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class PostgreSQLAtprotoMigrationStateStore(
    private val source: DataSource = requireNotNull(DatabaseConfig.initializedDataSource) { "Database is not initialized" },
) : AtprotoMigrationStateStore {
    override suspend fun get(accountId: Uuid): AtprotoMigrationState =
        withContext(Dispatchers.IO) {
            source.connection.use { connection ->
                connection
                    .prepareStatement(
                        """
                        SELECT account_id, activated, deactivated_at, delete_after, updated_at
                        FROM atproto_migration_state
                        WHERE account_id = ?::uuid
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.executeQuery().use { rows ->
                            if (!rows.next()) return@withContext AtprotoMigrationState(accountId = accountId)
                            AtprotoMigrationState(
                                accountId = Uuid.parse(rows.getString("account_id")),
                                activated = rows.getBoolean("activated"),
                                deactivatedAt = rows.getTimestamp("deactivated_at")?.let { Instant.fromEpochMilliseconds(it.time) },
                                deleteAfter = rows.getTimestamp("delete_after")?.let { Instant.fromEpochMilliseconds(it.time) },
                                updatedAt = Instant.fromEpochMilliseconds(rows.getTimestamp("updated_at").time),
                            )
                        }
                    }
            }
        }

    override suspend fun activate(
        accountId: Uuid,
        now: Instant,
    ): AtprotoMigrationState =
        withContext(Dispatchers.IO) {
            source.connection.use { connection ->
                connection.autoCommit = true
                connection
                    .prepareStatement(
                        """
                        INSERT INTO atproto_migration_state (account_id, activated, deactivated_at, delete_after, updated_at)
                        VALUES (?::uuid, TRUE, NULL, NULL, ?)
                        ON CONFLICT (account_id) DO UPDATE
                        SET activated = TRUE,
                            deactivated_at = NULL,
                            delete_after = NULL,
                            updated_at = EXCLUDED.updated_at
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.setTimestamp(2, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        statement.executeUpdate()
                    }
            }
            AtprotoMigrationState(accountId = accountId, activated = true, updatedAt = now)
        }

    override suspend fun deactivate(
        accountId: Uuid,
        deleteAfter: Instant?,
        now: Instant,
    ): AtprotoMigrationState =
        withContext(Dispatchers.IO) {
            source.connection.use { connection ->
                connection.autoCommit = true
                connection
                    .prepareStatement(
                        """
                        INSERT INTO atproto_migration_state (account_id, activated, deactivated_at, delete_after, updated_at)
                        VALUES (?::uuid, FALSE, ?, ?, ?)
                        ON CONFLICT (account_id) DO UPDATE
                        SET activated = FALSE,
                            deactivated_at = EXCLUDED.deactivated_at,
                            delete_after = EXCLUDED.delete_after,
                            updated_at = EXCLUDED.updated_at
                        """.trimIndent(),
                    ).use { statement ->
                        statement.setString(1, accountId.toString())
                        statement.setTimestamp(2, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        if (deleteAfter != null) {
                            statement.setTimestamp(3, Timestamp.from(java.time.Instant.ofEpochMilli(deleteAfter.toEpochMilliseconds())))
                        } else {
                            statement.setNull(3, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                        }
                        statement.setTimestamp(4, Timestamp.from(java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())))
                        statement.executeUpdate()
                    }
            }
            AtprotoMigrationState(
                accountId = accountId,
                activated = false,
                deactivatedAt = now,
                deleteAfter = deleteAfter,
                updatedAt = now,
            )
        }
}
