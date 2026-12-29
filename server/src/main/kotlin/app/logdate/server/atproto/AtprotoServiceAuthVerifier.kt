package app.logdate.server.atproto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcPublicKey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.identity.IdentityResolver
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Verifies short-lived AT Protocol service-auth JWTs against the caller DID's `#atproto` key.
 *
 * Replay protection bounds both entry count and retention to avoid unbounded memory growth.
 */
class AtprotoServiceAuthVerifier(
    private val identityResolver: IdentityResolver,
    private val clock: Clock = Clock.System,
    private val maxReplayEntries: Int = DEFAULT_MAX_REPLAY_ENTRIES,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val seenReplayKeys = ConcurrentHashMap<String, Instant>()

    data class VerifiedServiceAuth(
        val iss: AtprotoDid,
        val aud: String,
        val lxm: String,
        val exp: Long,
        val jti: String?,
        val didDocument: DidDocument,
    )

    suspend fun verify(
        token: String,
        expectedIssuer: AtprotoDid,
        expectedAudience: String,
        expectedMethod: String,
    ): Result<VerifiedServiceAuth> =
        runCatching {
            val parts = token.trim().split('.')
            require(parts.size == JWT_SEGMENTS) { "Service-auth token must be a compact JWT" }
            val header = decodeSegment<ServiceAuthJwtHeader>(parts[0], "header")
            val claims = decodeSegment<ServiceAuthJwtClaims>(parts[1], "claims")
            val curve =
                when (header.alg) {
                    EcCurve.P256.jwsAlgorithm -> EcCurve.P256
                    EcCurve.K256.jwsAlgorithm -> EcCurve.K256
                    else -> throw IllegalArgumentException("Unsupported service-auth signing algorithm")
                }
            validateClaims(claims, expectedIssuer, expectedAudience, expectedMethod)

            val document =
                identityResolver
                    .resolveDocument(expectedIssuer)
                    .getOrElse { throw IllegalArgumentException("Could not resolve DID document for $expectedIssuer") }
            require(document.id == expectedIssuer) { "Resolved DID document does not match issuer" }

            val publicKey = extractAtprotoSigningKey(document, expectedIssuer)
            require(publicKey.curve == curve) { "Service-auth alg does not match the DID signing key curve" }

            val signatureBytes = decodeBase64Url(parts[2], "signature")
            val payloadBytes = "${parts[0]}.${parts[1]}".encodeToByteArray()
            // JOSE allows non-low-S signatures; callers may sign with either Web Crypto or K-256 libraries.
            require(publicKey.verifySha256(payloadBytes, signatureBytes, allowHighS = true)) {
                "Service-auth signature verification failed"
            }

            val jti = claims.jti?.trim()?.takeIf(String::isNotEmpty)
            if (jti != null) {
                require(recordReplayKey("$expectedIssuer:$jti", Instant.fromEpochSeconds(claims.exp))) {
                    "Service-auth token has already been used"
                }
            }

            VerifiedServiceAuth(
                iss = expectedIssuer,
                aud = claims.aud,
                lxm = claims.lxm,
                exp = claims.exp,
                jti = jti,
                didDocument = document,
            )
        }

    private fun validateClaims(
        claims: ServiceAuthJwtClaims,
        expectedIssuer: AtprotoDid,
        expectedAudience: String,
        expectedMethod: String,
    ) {
        require(claims.iss == expectedIssuer.toString()) { "Service-auth iss does not match requested DID" }
        require(claims.aud == expectedAudience) { "Service-auth aud does not match this server DID" }
        require(claims.lxm == expectedMethod) { "Service-auth lxm does not match $expectedMethod" }
        val now = clock.now().epochSeconds
        val iat = claims.iat
        require(iat == null || iat <= now + MAX_FUTURE_SKEW_SECONDS) { "Service-auth iat is in the future" }
        require(claims.exp > now) { "Service-auth token has expired" }
        require(claims.exp <= now + MAX_ACCEPTED_LIFETIME_SECONDS) { "Service-auth token lifetime exceeds maximum window" }
    }

    private fun extractAtprotoSigningKey(
        document: DidDocument,
        did: AtprotoDid,
    ): EcPublicKey {
        val method =
            document.verificationMethod.firstOrNull { it.id == "$did#atproto" || it.id == "#atproto" }
                ?: throw IllegalArgumentException("DID document does not publish an #atproto verification method")
        val multibase =
            method.publicKeyMultibase?.trim()?.takeIf(String::isNotEmpty)
                ?: throw IllegalArgumentException("DID #atproto verification method has no publicKeyMultibase")
        return runCatching { EcPublicKey.fromMultikey(multibase) }
            .getOrElse { throw IllegalArgumentException("Invalid #atproto signing key multikey") }
    }

    private fun recordReplayKey(
        key: String,
        expiresAt: Instant,
    ): Boolean {
        val now = clock.now()
        seenReplayKeys.entries.removeIf { it.value <= now }
        if (seenReplayKeys.size >= maxReplayEntries && !seenReplayKeys.containsKey(key)) {
            val oldest = seenReplayKeys.entries.minByOrNull { it.value }
            if (oldest != null) seenReplayKeys.remove(oldest.key, oldest.value)
        }
        return seenReplayKeys.putIfAbsent(key, expiresAt) == null
    }

    private inline fun <reified T> decodeSegment(
        segment: String,
        label: String,
    ): T {
        val text = decodeBase64Url(segment, label).decodeToString()
        return runCatching { json.decodeFromString<T>(text) }
            .getOrElse { throw IllegalArgumentException("Malformed service-auth JWT $label") }
    }

    private fun decodeBase64Url(
        value: String,
        label: String,
    ): ByteArray {
        val padded =
            when (value.length % 4) {
                0 -> value
                2 -> "$value=="
                3 -> "$value="
                else -> throw IllegalArgumentException("Invalid base64url encoding in service-auth $label")
            }
        return runCatching { Base64.getUrlDecoder().decode(padded) }
            .getOrElse { throw IllegalArgumentException("Invalid base64url encoding in service-auth $label") }
    }

    @Serializable
    private data class ServiceAuthJwtHeader(
        val alg: String,
        val typ: String? = null,
    )

    @Serializable
    private data class ServiceAuthJwtClaims(
        val iss: String,
        val aud: String,
        val lxm: String,
        val exp: Long,
        val iat: Long? = null,
        val jti: String? = null,
    )

    companion object {
        const val CREATE_ACCOUNT_METHOD: String = "com.atproto.server.createAccount"
        private const val JWT_SEGMENTS = 3
        private const val MAX_FUTURE_SKEW_SECONDS = 60L
        private const val MAX_ACCEPTED_LIFETIME_SECONDS = 600L
        private const val DEFAULT_MAX_REPLAY_ENTRIES = 4_096
    }
}
