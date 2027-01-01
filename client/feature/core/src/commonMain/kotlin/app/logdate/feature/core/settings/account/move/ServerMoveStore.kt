package app.logdate.feature.core.settings.account.move

import app.logdate.client.datastore.KeyValueStorage
import app.logdate.shared.model.ServerCapability
import app.logdate.shared.model.ServerDescriptor
import app.logdate.shared.model.ServerProtocolFeature
import io.github.aakira.napier.Napier
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A server an account is moving from or to. */
@Serializable
data class MoveEndpoint(
    val origin: String,
    val descriptor: ServerDescriptor?,
) {
    /** The server's own name for itself, or its address when it gave none. */
    val name: String get() = descriptor?.displayName ?: origin.substringAfter("://").trimEnd('/')
}

/** Whether a move can preserve the account's existing AT Protocol DID across servers. */
@Serializable
enum class ServerMoveStrategy {
    /** Both source and destination advertise AT Protocol identity migration support. */
    PRESERVE_DID,

    /** At least one server lacks AT Protocol migration support (or the account has no portable DID). */
    FALLBACK_NEW_IDENTITY,
}

/** Result of checking whether a move from [source] to [destination] can preserve [did]. */
data class MigrationPlan(
    val strategy: ServerMoveStrategy,
    val didToPreserve: String? = null,
    val fallbackReason: String? = null,
)

/** Whether [this] server advertises AT Protocol identity support and PLC directory publishing. */
fun ServerDescriptor?.supportsDidPreservingMigration(): Boolean =
    this != null &&
        hasCapability(ServerCapability.ATPROTO_IDENTITY) &&
        hasProtocolFeature(ServerProtocolFeature.ATPROTO_PLC_PUBLISHING_V1)

/** Plans whether moving [currentDid] from [source] to [destination] preserves the DID or falls back. */
fun planServerMigration(
    source: MoveEndpoint,
    destination: MoveEndpoint,
    currentDid: String?,
): MigrationPlan {
    if (!source.descriptor.supportsDidPreservingMigration()) {
        return MigrationPlan(
            strategy = ServerMoveStrategy.FALLBACK_NEW_IDENTITY,
            fallbackReason = "source_unsupported",
        )
    }
    if (!destination.descriptor.supportsDidPreservingMigration()) {
        return MigrationPlan(
            strategy = ServerMoveStrategy.FALLBACK_NEW_IDENTITY,
            fallbackReason = "destination_unsupported",
        )
    }
    val portableDid =
        currentDid?.trim()?.takeIf { it.startsWith("did:plc:") }
            ?: return MigrationPlan(
                strategy = ServerMoveStrategy.FALLBACK_NEW_IDENTITY,
                fallbackReason = "no_portable_did",
            )
    return MigrationPlan(
        strategy = ServerMoveStrategy.PRESERVE_DID,
        didToPreserve = portableDid,
    )
}

/**
 * A move in progress, kept so it survives the app closing midway.
 *
 * @property committedAtMillis when the app switched to [to]; upload failures from before then
 *   belong to the old server
 * @property remoteOnlyMedia how many photos, videos and audio notes exist only on [from], so
 *   deleting the account there would lose them
 * @property strategy whether the move preserved the account's DID or used the fallback path
 * @property preservedDid the portable DID preserved across the move when [strategy] is [ServerMoveStrategy.PRESERVE_DID]
 * @property fellBackFromDidPreservation whether DID preservation was planned but had to fall back during commit
 * @property fallbackReason short machine-readable reason when the move used the fallback path
 */
@Serializable
data class ServerMoveRecord(
    val from: MoveEndpoint,
    val to: MoveEndpoint,
    val phase: Phase,
    val uploadTotal: Int = 0,
    val committedAtMillis: Long = 0,
    val remoteOnlyMedia: Int = 0,
    val strategy: ServerMoveStrategy = ServerMoveStrategy.FALLBACK_NEW_IDENTITY,
    val preservedDid: String? = null,
    val fellBackFromDidPreservation: Boolean = false,
    val fallbackReason: String? = null,
) {
    enum class Phase {
        /** Switching servers; if the app stopped here, the switch is finished on next start. */
        SWITCHING,

        /** Switched; this device's journal is uploading to [to]. */
        UPLOADING,
    }
}

class ServerMoveStore(
    private val storage: KeyValueStorage,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    suspend fun load(): ServerMoveRecord? {
        val value = storage.getString(KEY) ?: return null
        return runCatching { json.decodeFromString<ServerMoveRecord>(value) }
            .onFailure { Napier.e("Could not read the saved server move", it) }
            .getOrNull()
    }

    suspend fun save(record: ServerMoveRecord) = storage.putString(KEY, json.encodeToString(record))

    suspend fun clear() = storage.remove(KEY)

    private companion object {
        const val KEY = "account_server_move"
    }
}
