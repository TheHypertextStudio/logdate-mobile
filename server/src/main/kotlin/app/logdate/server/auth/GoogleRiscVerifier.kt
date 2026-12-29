package app.logdate.server.auth

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URL
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

object GoogleRiscEventTypes {
    const val SESSIONS_REVOKED = "https://schemas.openid.net/secevent/risc/event-type/sessions-revoked"
    const val TOKENS_REVOKED = "https://schemas.openid.net/secevent/oauth/event-type/tokens-revoked"
    const val TOKEN_REVOKED = "https://schemas.openid.net/secevent/oauth/event-type/token-revoked"
    const val ACCOUNT_DISABLED = "https://schemas.openid.net/secevent/risc/event-type/account-disabled"
    const val ACCOUNT_ENABLED = "https://schemas.openid.net/secevent/risc/event-type/account-enabled"
    const val ACCOUNT_CREDENTIAL_CHANGE_REQUIRED =
        "https://schemas.openid.net/secevent/risc/event-type/account-credential-change-required"
    const val VERIFICATION = "https://schemas.openid.net/secevent/risc/event-type/verification"
}

const val GOOGLE_RISC_WEBHOOK_PATH = "/webhooks/google/risc"
const val GOOGLE_RISC_DISCOVERY_URL = "https://accounts.google.com/.well-known/risc-configuration"
const val GOOGLE_RISC_DEFAULT_ISSUER = "https://accounts.google.com"
const val GOOGLE_RISC_DEFAULT_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs"

class GoogleRiscValidationException(
    val errorCode: String,
    override val message: String,
) : Exception(message)

sealed interface GoogleRiscEvent {
    val eventType: String

    data class SessionsRevoked(
        val googleSub: String,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.SESSIONS_REVOKED
    }

    data class TokensRevoked(
        val googleSub: String,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.TOKENS_REVOKED
    }

    data class TokenRevoked(
        val tokenType: String,
        val tokenIdentifierAlg: String,
        val token: String,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.TOKEN_REVOKED
    }

    data class AccountDisabled(
        val googleSub: String,
        val reason: String?,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.ACCOUNT_DISABLED
    }

    data class AccountEnabled(
        val googleSub: String,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.ACCOUNT_ENABLED
    }

    data class AccountCredentialChangeRequired(
        val googleSub: String,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.ACCOUNT_CREDENTIAL_CHANGE_REQUIRED
    }

    data class Verification(
        val state: String?,
    ) : GoogleRiscEvent {
        override val eventType: String = GoogleRiscEventTypes.VERIFICATION
    }

    data class Unknown(
        override val eventType: String,
    ) : GoogleRiscEvent
}

data class VerifiedGoogleRiscToken(
    val jti: String,
    val issuer: String,
    val audience: String,
    val issuedAtEpochSeconds: Long,
    val events: List<GoogleRiscEvent>,
)

data class GoogleRiscDiscoveryConfig(
    val issuer: String = GOOGLE_RISC_DEFAULT_ISSUER,
    val jwksUri: String = GOOGLE_RISC_DEFAULT_JWKS_URL,
)

class GoogleRiscKeyProvider(
    private val discoveryUrl: String = GOOGLE_RISC_DISCOVERY_URL,
    private val cacheTtl: Duration = 1.hours,
    private val minRefreshInterval: Duration = 30.seconds,
    private val clock: () -> Instant = { Clock.System.now() },
    private val discoveryLoader: suspend () -> GoogleRiscDiscoveryConfig = { fetchGoogleRiscDiscovery(discoveryUrl) },
    private val jwksLoader: suspend (String) -> JWKSet = { url -> withContext(Dispatchers.IO) { JWKSet.load(URI.create(url).toURL()) } },
) {
    private val discoveryMutex = Mutex()
    private val jwksMutex = Mutex()

    @Volatile
    private var cachedDiscovery: GoogleRiscDiscoveryConfig? = null

    @Volatile
    private var discoveryFetchedAt: Instant = Instant.DISTANT_PAST

    @Volatile
    private var cachedJwks: JWKSet? = null

    @Volatile
    private var jwksFetchedAt: Instant = Instant.DISTANT_PAST

    suspend fun discovery(): GoogleRiscDiscoveryConfig {
        val now = clock()
        cachedDiscovery?.let { existing ->
            if (now - discoveryFetchedAt < cacheTtl) return existing
        }
        return discoveryMutex.withLock {
            cachedDiscovery?.let { existing ->
                if (clock() - discoveryFetchedAt < cacheTtl) return@withLock existing
            }
            val loaded =
                try {
                    discoveryLoader()
                } catch (e: Exception) {
                    Napier.w("Falling back to default Google RISC discovery config", e)
                    GoogleRiscDiscoveryConfig()
                }
            cachedDiscovery = loaded
            discoveryFetchedAt = clock()
            loaded
        }
    }

    suspend fun rsaKeyForKid(
        kid: String,
        jwksUri: String,
    ): RSAKey? {
        val now = clock()
        cachedJwks?.let { set ->
            if (now - jwksFetchedAt < cacheTtl) {
                (set.getKeyByKeyId(kid) as? RSAKey)?.let { return it }
            }
        }
        return jwksMutex.withLock {
            val lockedNow = clock()
            cachedJwks?.let { set ->
                if (lockedNow - jwksFetchedAt < cacheTtl) {
                    (set.getKeyByKeyId(kid) as? RSAKey)?.let { return@withLock it }
                    if (lockedNow - jwksFetchedAt < minRefreshInterval) {
                        return@withLock null
                    }
                }
            }
            try {
                val fresh = jwksLoader(jwksUri)
                cachedJwks = fresh
                jwksFetchedAt = clock()
                fresh.getKeyByKeyId(kid) as? RSAKey
            } catch (e: Exception) {
                Napier.e("Failed to load Google RISC JWKS from $jwksUri", e)
                null
            }
        }
    }
}

private suspend fun fetchGoogleRiscDiscovery(url: String): GoogleRiscDiscoveryConfig =
    withContext(Dispatchers.IO) {
        val client = HttpClient.newBuilder().build()
        val request =
            HttpRequest
                .newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/json")
                .GET()
                .build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IllegalStateException("Google RISC discovery returned HTTP ${response.statusCode()}")
        }
        val json = Json.parseToJsonElement(response.body()).jsonObject
        val issuer = json["issuer"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: GOOGLE_RISC_DEFAULT_ISSUER
        val jwksUri = json["jwks_uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: GOOGLE_RISC_DEFAULT_JWKS_URL
        GoogleRiscDiscoveryConfig(issuer = issuer, jwksUri = jwksUri)
    }

/**
 * Verifies Google Cross-Account Protection (RISC) Security Event Tokens (SETs).
 * Intentionally does NOT reject on `exp` per Google's RISC specification.
 */
class GoogleRiscTokenVerifier(
    val allowedClientIds: Set<String>,
    private val keyProvider: GoogleRiscKeyProvider = GoogleRiscKeyProvider(),
) {
    fun isConfigured(): Boolean = allowedClientIds.isNotEmpty()

    suspend fun verify(rawToken: String): VerifiedGoogleRiscToken {
        val signedJwt = parseSignedJwt(rawToken)
        val discovery = keyProvider.discovery()
        verifySignature(signedJwt, discovery.jwksUri)
        val payloadJson = parsePayloadObject(signedJwt)
        return validateClaims(payloadJson, discovery.issuer)
    }

    private fun parseSignedJwt(rawToken: String): SignedJWT {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) {
            throw GoogleRiscValidationException("invalid_request", "Empty SET body.")
        }
        return try {
            SignedJWT.parse(trimmed)
        } catch (_: Exception) {
            throw GoogleRiscValidationException("invalid_request", "Malformed SET compact JWS.")
        }
    }

    private suspend fun verifySignature(
        signedJwt: SignedJWT,
        jwksUri: String,
    ) {
        val header = signedJwt.header
        if (header.algorithm != JWSAlgorithm.RS256) {
            throw GoogleRiscValidationException("invalid_request", "Unsupported SET alg ${header.algorithm.name}; expected RS256.")
        }
        val kid =
            header.keyID?.takeIf { it.isNotBlank() }
                ?: throw GoogleRiscValidationException("invalid_key", "SET header is missing kid.")
        val rsaKey =
            keyProvider.rsaKeyForKid(kid, jwksUri)
                ?: throw GoogleRiscValidationException("invalid_key", "Unknown signing key id $kid.")
        val signatureValid =
            try {
                signedJwt.verify(RSASSAVerifier(rsaKey.toRSAPublicKey()))
            } catch (_: Exception) {
                false
            }
        if (!signatureValid) {
            throw GoogleRiscValidationException("authentication_failed", "SET signature verification failed.")
        }
    }

    private fun parsePayloadObject(signedJwt: SignedJWT): JsonObject =
        try {
            Json.parseToJsonElement(signedJwt.payload.toString()).jsonObject
        } catch (_: Exception) {
            throw GoogleRiscValidationException("invalid_request", "Malformed SET JSON payload.")
        }

    private fun validateClaims(
        payloadJson: JsonObject,
        expectedIssuer: String,
    ): VerifiedGoogleRiscToken {
        val issuer =
            payloadJson["iss"]?.jsonPrimitive?.contentOrNull
                ?: throw GoogleRiscValidationException("invalid_request", "SET is missing iss.")
        if (!isGoogleIssuer(issuer, expectedIssuer)) {
            throw GoogleRiscValidationException("invalid_request", "SET issuer does not match Google RISC.")
        }
        val matchedAudience =
            extractAudiences(payloadJson).firstOrNull { it in allowedClientIds }
                ?: throw GoogleRiscValidationException("invalid_request", "SET audience does not match any configured Google client ID.")
        val jti =
            payloadJson["jti"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: throw GoogleRiscValidationException("invalid_request", "SET is missing jti.")
        val iat =
            (payloadJson["iat"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
                ?: throw GoogleRiscValidationException("invalid_request", "SET is missing numeric iat.")
        val eventsObj =
            payloadJson["events"] as? JsonObject
                ?: throw GoogleRiscValidationException("invalid_request", "SET is missing events object.")
        if (eventsObj.isEmpty()) {
            throw GoogleRiscValidationException("invalid_request", "SET events object is empty.")
        }
        val events = parseEvents(eventsObj, expectedIssuer)
        return VerifiedGoogleRiscToken(
            jti = jti,
            issuer = issuer,
            audience = matchedAudience,
            issuedAtEpochSeconds = iat,
            events = events,
        )
    }

    private fun normalizeIssuer(issuer: String): String = issuer.trim().trimEnd('/')

    private fun isGoogleIssuer(
        issuer: String,
        expectedIssuer: String,
    ): Boolean {
        val normalized = normalizeIssuer(issuer)
        return normalized == normalizeIssuer(expectedIssuer) ||
            normalized == "https://accounts.google.com" ||
            normalized == "accounts.google.com"
    }

    private fun extractAudiences(payload: JsonObject): List<String> {
        val aud = payload["aud"] ?: return emptyList()
        return when (aud) {
            is JsonPrimitive -> {
                listOfNotNull(aud.contentOrNull?.takeIf { it.isNotBlank() })
            }

            is kotlinx.serialization.json.JsonArray -> {
                aud.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            }

            else -> {
                emptyList()
            }
        }
    }

    private fun extractGoogleSub(
        detail: JsonObject,
        expectedIssuer: String,
    ): String? {
        val subject = detail["subject"] as? JsonObject ?: return null
        val sub =
            subject["sub"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotBlank() } ?: return null
        val subjectType = subject["subject_type"]?.jsonPrimitive?.contentOrNull
        if (subjectType == "iss-sub" || subjectType == null) {
            val subjectIss = subject["iss"]?.jsonPrimitive?.contentOrNull
            if (subjectIss != null && !isGoogleIssuer(subjectIss, expectedIssuer)) {
                return null
            }
        }
        return sub
    }

    private fun parseEvents(
        eventsObj: JsonObject,
        expectedIssuer: String,
    ): List<GoogleRiscEvent> =
        eventsObj.entries.map { (eventType, rawDetail) ->
            val detail = rawDetail as? JsonObject ?: JsonObject(emptyMap())
            when (eventType) {
                GoogleRiscEventTypes.VERIFICATION -> {
                    GoogleRiscEvent.Verification(state = detail["state"]?.jsonPrimitive?.contentOrNull)
                }

                GoogleRiscEventTypes.SESSIONS_REVOKED -> {
                    GoogleRiscEvent.SessionsRevoked(
                        googleSub =
                            extractGoogleSub(detail, expectedIssuer)
                                ?: throw GoogleRiscValidationException("invalid_request", "Missing subject for $eventType."),
                    )
                }

                GoogleRiscEventTypes.TOKENS_REVOKED -> {
                    GoogleRiscEvent.TokensRevoked(
                        googleSub =
                            extractGoogleSub(detail, expectedIssuer)
                                ?: throw GoogleRiscValidationException("invalid_request", "Missing subject for $eventType."),
                    )
                }

                GoogleRiscEventTypes.TOKEN_REVOKED -> {
                    val subject = detail["subject"] as? JsonObject
                    val tokenType = subject?.get("token_type")?.jsonPrimitive?.contentOrNull
                    val alg = subject?.get("token_identifier_alg")?.jsonPrimitive?.contentOrNull
                    val token = subject?.get("token")?.jsonPrimitive?.contentOrNull
                    if (tokenType.isNullOrBlank() || alg.isNullOrBlank() || token.isNullOrBlank()) {
                        throw GoogleRiscValidationException("invalid_request", "Missing token subject for $eventType.")
                    }
                    GoogleRiscEvent.TokenRevoked(tokenType, alg, token)
                }

                GoogleRiscEventTypes.ACCOUNT_DISABLED -> {
                    GoogleRiscEvent.AccountDisabled(
                        googleSub =
                            extractGoogleSub(detail, expectedIssuer)
                                ?: throw GoogleRiscValidationException("invalid_request", "Missing subject for $eventType."),
                        reason = detail["reason"]?.jsonPrimitive?.contentOrNull,
                    )
                }

                GoogleRiscEventTypes.ACCOUNT_ENABLED -> {
                    GoogleRiscEvent.AccountEnabled(
                        googleSub =
                            extractGoogleSub(detail, expectedIssuer)
                                ?: throw GoogleRiscValidationException("invalid_request", "Missing subject for $eventType."),
                    )
                }

                GoogleRiscEventTypes.ACCOUNT_CREDENTIAL_CHANGE_REQUIRED -> {
                    GoogleRiscEvent.AccountCredentialChangeRequired(
                        googleSub =
                            extractGoogleSub(detail, expectedIssuer)
                                ?: throw GoogleRiscValidationException("invalid_request", "Missing subject for $eventType."),
                    )
                }

                else -> {
                    GoogleRiscEvent.Unknown(eventType)
                }
            }
        }
}
