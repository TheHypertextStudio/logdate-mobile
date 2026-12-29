package app.logdate.server.oauth

import app.logdate.server.database.OAuthExternalContentUsageTable
import app.logdate.server.database.dbQuery
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks per-account bytes written by third-party OAuth apps so LogDate never pays to host
 * unbounded external ATProto records or blobs.
 */
interface ExternalContentUsageStore {
    /**
     * Atomically reserves [bytes] for [subjectDid] if the new total does not exceed [maxBytes].
     * Returns `true` when reserved, or `false` when the cap would be exceeded.
     */
    suspend fun tryReserve(
        subjectDid: String,
        bytes: Long,
        maxBytes: Long,
    ): Boolean

    /**
     * Releases up to [bytes] previously reserved for [subjectDid] (e.g., when a write fails).
     */
    suspend fun release(
        subjectDid: String,
        bytes: Long,
    )

    /**
     * Returns the current reserved byte total for [subjectDid].
     */
    suspend fun bytesUsed(subjectDid: String): Long
}

class InMemoryExternalContentUsageStore : ExternalContentUsageStore {
    private val lock = Any()
    private val usage = ConcurrentHashMap<String, Long>()

    override suspend fun tryReserve(
        subjectDid: String,
        bytes: Long,
        maxBytes: Long,
    ): Boolean {
        if (bytes < 0L) return false
        if (bytes == 0L) return true
        return synchronized(lock) {
            val current = usage[subjectDid] ?: 0L
            if (current > maxBytes - bytes) return@synchronized false
            usage[subjectDid] = current + bytes
            true
        }
    }

    override suspend fun release(
        subjectDid: String,
        bytes: Long,
    ) {
        if (bytes <= 0L) return
        synchronized(lock) {
            val current = usage[subjectDid] ?: 0L
            usage[subjectDid] = (current - bytes).coerceAtLeast(0L)
        }
    }

    override suspend fun bytesUsed(subjectDid: String): Long = usage[subjectDid] ?: 0L
}

internal class PostgreSQLExternalContentUsageStore : ExternalContentUsageStore {
    override suspend fun tryReserve(
        subjectDid: String,
        bytes: Long,
        maxBytes: Long,
    ): Boolean {
        if (bytes < 0L) return false
        if (bytes == 0L) return true
        return dbQuery {
            OAuthExternalContentUsageTable.insertIgnore {
                it[OAuthExternalContentUsageTable.subjectDid] = subjectDid
                it[bytesUsed] = 0L
                it[updatedAt] = CurrentTimestamp
            }
            val current =
                OAuthExternalContentUsageTable
                    .selectAll()
                    .where { OAuthExternalContentUsageTable.subjectDid eq subjectDid }
                    .forUpdate()
                    .single()[OAuthExternalContentUsageTable.bytesUsed]
            if (current > maxBytes - bytes) return@dbQuery false
            OAuthExternalContentUsageTable.update({ OAuthExternalContentUsageTable.subjectDid eq subjectDid }) {
                it[bytesUsed] = current + bytes
                it[updatedAt] = CurrentTimestamp
            }
            true
        }
    }

    override suspend fun release(
        subjectDid: String,
        bytes: Long,
    ) {
        if (bytes <= 0L) return
        dbQuery {
            val existing =
                OAuthExternalContentUsageTable
                    .selectAll()
                    .where { OAuthExternalContentUsageTable.subjectDid eq subjectDid }
                    .forUpdate()
                    .singleOrNull()
                    ?: return@dbQuery
            val updated = (existing[OAuthExternalContentUsageTable.bytesUsed] - bytes).coerceAtLeast(0L)
            OAuthExternalContentUsageTable.update({ OAuthExternalContentUsageTable.subjectDid eq subjectDid }) {
                it[bytesUsed] = updated
                it[updatedAt] = CurrentTimestamp
            }
        }
    }

    override suspend fun bytesUsed(subjectDid: String): Long =
        dbQuery {
            OAuthExternalContentUsageTable
                .selectAll()
                .where { OAuthExternalContentUsageTable.subjectDid eq subjectDid }
                .singleOrNull()
                ?.get(OAuthExternalContentUsageTable.bytesUsed)
                ?: 0L
        }
}

/**
 * Per-account storage cap for non-LogDate repo records and blobs written by third-party OAuth apps.
 */
data class ExternalContentQuota(
    val maxBytesPerAccount: Long = DEFAULT_MAX_BYTES,
    val usageStore: ExternalContentUsageStore = InMemoryExternalContentUsageStore(),
) {
    init {
        require(maxBytesPerAccount >= 0L) { "maxBytesPerAccount must be non-negative" }
    }

    suspend fun tryReserve(
        subjectDid: String,
        bytes: Long,
    ): Boolean = usageStore.tryReserve(subjectDid, bytes, maxBytesPerAccount)

    suspend fun release(
        subjectDid: String,
        bytes: Long,
    ) {
        usageStore.release(subjectDid, bytes)
    }

    companion object {
        const val ENV_MAX_BYTES = "LOGDATE_EXTERNAL_CONTENT_MAX_BYTES"
        const val DEFAULT_MAX_BYTES: Long = 25L * 1024L * 1024L

        fun maxBytesFromEnvironment(readEnv: (String) -> String? = System::getenv): Long {
            val raw = readEnv(ENV_MAX_BYTES)?.trim()?.takeIf(String::isNotEmpty) ?: return DEFAULT_MAX_BYTES
            return raw.toLongOrNull()?.takeIf { it >= 0L } ?: DEFAULT_MAX_BYTES
        }

        fun fromEnvironment(
            usageStore: ExternalContentUsageStore = InMemoryExternalContentUsageStore(),
            readEnv: (String) -> String? = System::getenv,
        ): ExternalContentQuota =
            ExternalContentQuota(
                maxBytesPerAccount = maxBytesFromEnvironment(readEnv),
                usageStore = usageStore,
            )
    }
}
