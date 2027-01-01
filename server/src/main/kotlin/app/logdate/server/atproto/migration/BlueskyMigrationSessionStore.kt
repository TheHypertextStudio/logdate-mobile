@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto.migration

import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Ephemeral, bounded in-memory state for guided Bluesky-to-LogDate migrations.
 *
 * Source PDS session tokens are encrypted in memory with an ephemeral per-process AES-256-GCM key
 * and scrubbed upon completion, failure cleanup, or expiry. Bluesky passwords and PLC confirmation
 * tokens are never stored here.
 */
class BlueskyMigrationSessionStore(
    private val clock: Clock = Clock.System,
    private val ttl: Duration = DEFAULT_TTL,
    private val maxSessions: Int = BlueskyMigrationConfig.DEFAULT_MAX_SESSIONS,
) {
    private val secureRandom = SecureRandom()
    private val ephemeralKey = SecretKeySpec(ByteArray(AES_KEY_BYTES).also(secureRandom::nextBytes), "AES")
    private val sessions = ConcurrentHashMap<String, StoredMigrationSession>()
    private val latestByAccount = ConcurrentHashMap<Uuid, String>()

    data class StoredMigrationSession(
        val migrationId: String,
        val accountId: Uuid,
        val did: String,
        val handle: String,
        val sourcePdsUrl: String,
        val mode: BlueskyMigrationMode = BlueskyMigrationMode.IDENTITY_ONLY,
        val phase: BlueskyMigrationPhase = BlueskyMigrationPhase.INSPECTED,
        val estimatedRepoBytes: Long? = null,
        val blobCount: Int = 0,
        val importedRecords: Int = 0,
        val importedBlobs: Int = 0,
        val importedCollectionCounts: Map<String, Int> = emptyMap(),
        val reservedSigningKeyDidKey: String? = null,
        val plannedCredentials: PlannedDidCredentials? = null,
        val passkeyChallenge: String? = null,
        val encryptedAccessJwt: String? = null,
        val encryptedRefreshJwt: String? = null,
        val sourceDeactivated: Boolean? = null,
        val sourceDeactivationNote: String? = null,
        val failureReason: String? = null,
        val updatedAt: Instant,
        val expiresAt: Instant,
    ) {
        override fun toString(): String =
            "StoredMigrationSession(migrationId=$migrationId, accountId=$accountId, did=$did, phase=$phase, mode=$mode)"
    }

    fun save(
        accountId: Uuid,
        did: String,
        handle: String,
        sourcePdsUrl: String,
        accessJwt: String,
        refreshJwt: String?,
        estimatedRepoBytes: Long?,
        blobCount: Int,
    ): StoredMigrationSession {
        val now = clock.now()
        pruneExpired(now)
        trimToCapacity()
        val id = Uuid.random().toString()
        val record =
            StoredMigrationSession(
                migrationId = id,
                accountId = accountId,
                did = did,
                handle = handle,
                sourcePdsUrl = sourcePdsUrl,
                estimatedRepoBytes = estimatedRepoBytes,
                blobCount = blobCount,
                encryptedAccessJwt = encryptToken(accountId, id, accessJwt),
                encryptedRefreshJwt = refreshJwt?.let { encryptToken(accountId, id, it) },
                updatedAt = now,
                expiresAt = now + ttl,
            )
        sessions[id] = record
        latestByAccount[accountId] = id
        return record
    }

    fun findForAccount(
        accountId: Uuid,
        migrationId: String,
    ): StoredMigrationSession? {
        val now = clock.now()
        pruneExpired(now)
        val record = sessions[migrationId] ?: return null
        if (record.accountId != accountId || record.expiresAt <= now) return null
        return record
    }

    fun findLatestForAccount(accountId: Uuid): StoredMigrationSession? {
        val id = latestByAccount[accountId] ?: return null
        return findForAccount(accountId, id)
    }

    fun update(
        accountId: Uuid,
        migrationId: String,
        transform: (StoredMigrationSession) -> StoredMigrationSession,
    ): StoredMigrationSession? {
        val now = clock.now()
        pruneExpired(now)
        return sessions
            .computeIfPresent(migrationId) { _, current ->
                if (current.accountId != accountId) return@computeIfPresent current
                transform(current).copy(updatedAt = now, expiresAt = now + ttl)
            }?.takeIf { it.accountId == accountId }
    }

    fun decryptAccessJwt(session: StoredMigrationSession): String? =
        session.encryptedAccessJwt?.let { decryptToken(session.accountId, session.migrationId, it) }

    fun decryptRefreshJwt(session: StoredMigrationSession): String? =
        session.encryptedRefreshJwt?.let { decryptToken(session.accountId, session.migrationId, it) }

    private fun encryptToken(
        accountId: Uuid,
        migrationId: String,
        plaintext: String,
    ): String {
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, ephemeralKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("$accountId:$migrationId".encodeToByteArray())
        val encrypted = cipher.doFinal(plaintext.encodeToByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(iv + encrypted)
    }

    private fun decryptToken(
        accountId: Uuid,
        migrationId: String,
        ciphertext: String,
    ): String {
        val combined = Base64.getUrlDecoder().decode(ciphertext)
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val body = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, ephemeralKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("$accountId:$migrationId".encodeToByteArray())
        return cipher.doFinal(body).decodeToString()
    }

    private fun pruneExpired(now: Instant) {
        val expired = sessions.entries.filter { it.value.expiresAt <= now }
        for ((id, record) in expired) {
            if (sessions.remove(id, record)) {
                latestByAccount.remove(record.accountId, id)
            }
        }
    }

    private fun trimToCapacity() {
        while (sessions.size >= maxSessions) {
            val oldest = sessions.entries.minByOrNull { it.value.updatedAt } ?: return
            if (sessions.remove(oldest.key, oldest.value)) {
                latestByAccount.remove(oldest.value.accountId, oldest.key)
            }
        }
    }

    companion object {
        private const val AES_KEY_BYTES = 32
        private const val AES_GCM = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private val DEFAULT_TTL: Duration = 30.minutes
    }
}
