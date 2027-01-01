@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * ATProto PDS repository hosting activation state for an account.
 *
 * Kept separate from `accounts.is_active` so standard ATProto account migration
 * (`deactivateAccount` / `activateAccount`) never locks the owner out of `/api/v1` endpoints.
 */
data class AtprotoMigrationState(
    val accountId: Uuid,
    val activated: Boolean = true,
    val deactivatedAt: Instant? = null,
    val deleteAfter: Instant? = null,
    val updatedAt: Instant = Clock.System.now(),
)

interface AtprotoMigrationStateStore {
    suspend fun get(accountId: Uuid): AtprotoMigrationState

    suspend fun activate(
        accountId: Uuid,
        now: Instant = Clock.System.now(),
    ): AtprotoMigrationState

    suspend fun deactivate(
        accountId: Uuid,
        deleteAfter: Instant? = null,
        now: Instant = Clock.System.now(),
    ): AtprotoMigrationState
}

class InMemoryAtprotoMigrationStateStore : AtprotoMigrationStateStore {
    private val states = ConcurrentHashMap<Uuid, AtprotoMigrationState>()

    override suspend fun get(accountId: Uuid): AtprotoMigrationState = states[accountId] ?: AtprotoMigrationState(accountId = accountId)

    override suspend fun activate(
        accountId: Uuid,
        now: Instant,
    ): AtprotoMigrationState {
        val state =
            AtprotoMigrationState(
                accountId = accountId,
                activated = true,
                deactivatedAt = null,
                deleteAfter = null,
                updatedAt = now,
            )
        states[accountId] = state
        return state
    }

    override suspend fun deactivate(
        accountId: Uuid,
        deleteAfter: Instant?,
        now: Instant,
    ): AtprotoMigrationState {
        val state =
            AtprotoMigrationState(
                accountId = accountId,
                activated = false,
                deactivatedAt = now,
                deleteAfter = deleteAfter,
                updatedAt = now,
            )
        states[accountId] = state
        return state
    }
}
