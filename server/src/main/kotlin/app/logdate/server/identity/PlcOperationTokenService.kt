@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.identity

import app.logdate.server.auth.Account
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Issues and verifies single-use, short-lived confirmation tokens for
 * `com.atproto.identity.requestPlcOperationSignature` and `signPlcOperation`.
 *
 * Only SHA-256 digests of issued tokens are held in memory, bounded by both count and TTL.
 */
class PlcOperationTokenService(
    private val clock: Clock = Clock.System,
    private val ttl: Duration = DEFAULT_TTL,
    private val maxStoredTokens: Int = MAX_STORED_TOKENS,
    private val deliverToken: suspend (account: Account, token: String, expiresAt: Instant) -> Unit = { _, _, _ -> },
) {
    private val random = SecureRandom()
    private val tokens = ConcurrentHashMap<String, StoredToken>()

    private data class StoredToken(
        val accountId: Uuid,
        val did: String,
        val expiresAt: Instant,
    )

    suspend fun requestToken(
        account: Account,
        did: String,
    ): Instant {
        val now = clock.now()
        pruneExpired(now)
        if (tokens.size >= maxStoredTokens) {
            val oldest = tokens.entries.minByOrNull { it.value.expiresAt }
            if (oldest != null) tokens.remove(oldest.key)
        }
        val raw = generateToken()
        val expiresAt = now + ttl
        tokens[sha256Hex(raw)] = StoredToken(accountId = account.id, did = did, expiresAt = expiresAt)
        deliverToken(account, raw, expiresAt)
        return expiresAt
    }

    fun consume(
        accountId: Uuid,
        did: String,
        rawToken: String,
    ): Boolean {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_TOKEN_LENGTH) return false
        val now = clock.now()
        pruneExpired(now)
        val digest = sha256Hex(trimmed)
        val entry = tokens[digest] ?: return false
        if (entry.accountId != accountId || entry.did != did || entry.expiresAt <= now) {
            return false
        }
        return tokens.remove(digest, entry)
    }

    private fun pruneExpired(now: Instant) {
        tokens.entries.removeIf { it.value.expiresAt <= now }
    }

    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun sha256Hex(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
        return bytes.joinToString(separator = "") { "%02x".format(it) }
    }

    companion object {
        private const val TOKEN_BYTES = 24
        private const val MAX_TOKEN_LENGTH = 256
        private const val MAX_STORED_TOKENS = 4_096
        private val DEFAULT_TTL: Duration = 10.minutes
    }
}
