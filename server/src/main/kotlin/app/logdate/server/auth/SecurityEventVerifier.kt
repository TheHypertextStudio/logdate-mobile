package app.logdate.server.auth

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

const val SECURITY_EVENTS_WEBHOOK_BASE_PATH = "/webhooks/security-events"
const val GOOGLE_RISC_PROVIDER_ID = "google"
const val GOOGLE_RISC_DISCOVERY_URL = "https://accounts.google.com/.well-known/risc-configuration"
const val GOOGLE_RISC_DEFAULT_ISSUER = "https://accounts.google.com"
const val GOOGLE_RISC_DEFAULT_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs"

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

class SecurityEventValidationException(
    val errorCode: String,
    override val message: String,
) : Exception(message)

sealed interface SecurityEvent {
    val eventType: String

    data class SessionsRevoked(
        override val eventType: String,
        val subject: String,
    ) : SecurityEvent

    data class TokensRevoked(
        override val eventType: String,
        val subject: String,
    ) : SecurityEvent

    data class TokenRevoked(
        override val eventType: String,
        val tokenType: String,
        val tokenIdentifierAlg: String,
        val token: String,
    ) : SecurityEvent

    data class AccountDisabled(
        override val eventType: String,
        val subject: String,
        val reason: String?,
    ) : SecurityEvent

    data class AccountEnabled(
        override val eventType: String,
        val subject: String,
    ) : SecurityEvent

    data class CredentialChangeRequired(
        override val eventType: String,
        val subject: String,
    ) : SecurityEvent

    data class Verification(
        override val eventType: String,
        val state: String?,
    ) : SecurityEvent

    data class Unknown(
        override val eventType: String,
    ) : SecurityEvent
}

data class VerifiedSecurityEventToken(
    val providerId: String,
    val jti: String,
    val issuer: String,
    val audience: String,
    val issuedAtEpochSeconds: Long,
    val events: List<SecurityEvent>,
)

data class SecurityEventDiscoveryConfig(
    val issuer: String,
    val jwksUri: String,
)

data class SecurityEventProviderProfile(
    val providerId: String,
    val identityProvider: IdentityProvider?,
    val discoveryUrl: String? = null,
    val defaultIssuer: String,
    val defaultJwksUrl: String,
    val acceptedIssuers: Set<String> = emptySet(),
    val allowedAlgorithms: Set<JWSAlgorithm> = setOf(JWSAlgorithm.RS256),
    val enforceExpiration: Boolean = false,
    val parseEvents: (JsonObject, Set<String>) -> List<SecurityEvent>,
)

class SecurityEventKeyProvider(
    private val defaultDiscovery: SecurityEventDiscoveryConfig,
    private val discoveryUrl: String? = null,
    private val cacheTtl: Duration = 1.hours,
    private val minRefreshInterval: Duration = 30.seconds,
    private val clock: () -> Instant = { Clock.System.now() },
    private val discoveryLoader: suspend () -> SecurityEventDiscoveryConfig = {
        discoveryUrl?.let { fetchSecurityEventDiscovery(it, defaultDiscovery) } ?: defaultDiscovery
    },
    private val jwksLoader: suspend (String) -> JWKSet = { url ->
        withContext(Dispatchers.IO) { JWKSet.load(URI.create(url).toURL()) }
    },
) {
    private val discoveryMutex = Mutex()
    private val jwksMutex = Mutex()

    @Volatile
    private var cachedDiscovery: SecurityEventDiscoveryConfig? = null

    @Volatile
    private var discoveryFetchedAt: Instant = Instant.DISTANT_PAST

    @Volatile
    private var cachedJwks: JWKSet? = null

    @Volatile
    private var jwksFetchedAt: Instant = Instant.DISTANT_PAST

    suspend fun discovery(): SecurityEventDiscoveryConfig {
        if (discoveryUrl == null) return defaultDiscovery
        val now = clock()
        cachedDiscovery?.let { if (now - discoveryFetchedAt < cacheTtl) return it }
        return discoveryMutex.withLock {
            cachedDiscovery?.let { if (clock() - discoveryFetchedAt < cacheTtl) return@withLock it }
            val loaded =
                try {
                    discoveryLoader()
                } catch (e: Exception) {
                    Napier.w("Falling back to default discovery config for $discoveryUrl", e)
                    defaultDiscovery
                }
            cachedDiscovery = loaded
            discoveryFetchedAt = clock()
            loaded
        }
    }

    suspend fun keyForKid(
        kid: String,
        jwksUri: String,
    ): JWK? {
        val now = clock()
        cachedJwks?.let { set ->
            if (now - jwksFetchedAt < cacheTtl) {
                set.getKeyByKeyId(kid)?.let { return it }
            }
        }
        return jwksMutex.withLock {
            val lockedNow = clock()
            cachedJwks?.let { set ->
                if (lockedNow - jwksFetchedAt < cacheTtl) {
                    set.getKeyByKeyId(kid)?.let { return@withLock it }
                    if (lockedNow - jwksFetchedAt < minRefreshInterval) return@withLock null
                }
            }
            try {
                val fresh = jwksLoader(jwksUri)
                cachedJwks = fresh
                jwksFetchedAt = clock()
                fresh.getKeyByKeyId(kid)
            } catch (e: Exception) {
                Napier.e("Failed to load JWKS from $jwksUri", e)
                null
            }
        }
    }
}

private suspend fun fetchSecurityEventDiscovery(
    url: String,
    fallback: SecurityEventDiscoveryConfig,
): SecurityEventDiscoveryConfig =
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
            throw IllegalStateException("Discovery returned HTTP ${response.statusCode()}")
        }
        val json = Json.parseToJsonElement(response.body()).jsonObject
        val issuer = json["issuer"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback.issuer
        val jwksUri = json["jwks_uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback.jwksUri
        SecurityEventDiscoveryConfig(issuer = issuer, jwksUri = jwksUri)
    }

/**
 * Provider-agnostic RFC 8417 Security Event Token verifier using Nimbus JOSE + JWT.
 */
class SecurityEventTokenVerifier(
    val profile: SecurityEventProviderProfile,
    val allowedClientIds: Set<String>,
    private val keyProvider: SecurityEventKeyProvider =
        SecurityEventKeyProvider(
            defaultDiscovery = SecurityEventDiscoveryConfig(profile.defaultIssuer, profile.defaultJwksUrl),
            discoveryUrl = profile.discoveryUrl,
        ),
    private val clock: () -> Instant = { Clock.System.now() },
) {
    fun isConfigured(): Boolean = allowedClientIds.isNotEmpty()

    suspend fun verify(rawToken: String): VerifiedSecurityEventToken {
        val signedJwt = parseSignedJwt(rawToken)
        val discovery = keyProvider.discovery()
        verifySignature(signedJwt, discovery.jwksUri)
        val payloadJson = parsePayloadObject(signedJwt)
        return validateClaims(payloadJson, discovery.issuer)
    }

    private fun parseSignedJwt(rawToken: String): SignedJWT {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) throw SecurityEventValidationException("invalid_request", "Empty SET body.")
        return try {
            SignedJWT.parse(trimmed)
        } catch (_: Exception) {
            throw SecurityEventValidationException("invalid_request", "Malformed SET compact JWS.")
        }
    }

    private suspend fun verifySignature(
        signedJwt: SignedJWT,
        jwksUri: String,
    ) {
        val header = signedJwt.header
        if (header.algorithm !in profile.allowedAlgorithms) {
            throw SecurityEventValidationException("invalid_request", "Unsupported SET alg ${header.algorithm.name}.")
        }
        val kid =
            header.keyID?.takeIf { it.isNotBlank() }
                ?: throw SecurityEventValidationException("invalid_key", "SET header is missing kid.")
        val jwk =
            keyProvider.keyForKid(kid, jwksUri)
                ?: throw SecurityEventValidationException("invalid_key", "Unknown signing key id $kid.")
        val valid = verifyJwkSignature(signedJwt, jwk)
        if (!valid) {
            throw SecurityEventValidationException("authentication_failed", "SET signature verification failed.")
        }
    }

    private fun verifyJwkSignature(
        signedJwt: SignedJWT,
        jwk: JWK,
    ): Boolean =
        try {
            when (jwk) {
                is RSAKey -> signedJwt.verify(RSASSAVerifier(jwk.toRSAPublicKey()))
                is ECKey -> signedJwt.verify(ECDSAVerifier(jwk.toECPublicKey()))
                else -> false
            }
        } catch (_: Exception) {
            false
        }

    private fun parsePayloadObject(signedJwt: SignedJWT): JsonObject =
        try {
            Json.parseToJsonElement(signedJwt.payload.toString()).jsonObject
        } catch (_: Exception) {
            throw SecurityEventValidationException("invalid_request", "Malformed SET JSON payload.")
        }

    private fun validateClaims(
        payloadJson: JsonObject,
        discoveredIssuer: String,
    ): VerifiedSecurityEventToken {
        val acceptedIssuers =
            (profile.acceptedIssuers + discoveredIssuer)
                .map { it.trim().trimEnd('/') }
                .filter { it.isNotEmpty() }
                .toSet()
        val issuer =
            payloadJson["iss"]?.jsonPrimitive?.contentOrNull
                ?: throw SecurityEventValidationException("invalid_request", "SET is missing iss.")
        if (issuer.trim().trimEnd('/') !in acceptedIssuers) {
            throw SecurityEventValidationException("invalid_request", "SET issuer does not match provider.")
        }
        val matchedAudience =
            extractAudiences(payloadJson).firstOrNull { it in allowedClientIds }
                ?: throw SecurityEventValidationException("invalid_request", "SET audience does not match any configured client ID.")
        if (profile.enforceExpiration) {
            val exp = (payloadJson["exp"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
            if (exp != null && exp < clock().epochSeconds) {
                throw SecurityEventValidationException("invalid_request", "SET has expired.")
            }
        }
        val jti =
            payloadJson["jti"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: throw SecurityEventValidationException("invalid_request", "SET is missing jti.")
        val iat =
            (payloadJson["iat"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
                ?: throw SecurityEventValidationException("invalid_request", "SET is missing numeric iat.")
        val eventsObj =
            payloadJson["events"] as? JsonObject
                ?: throw SecurityEventValidationException("invalid_request", "SET is missing events object.")
        if (eventsObj.isEmpty()) throw SecurityEventValidationException("invalid_request", "SET events object is empty.")
        return VerifiedSecurityEventToken(
            providerId = profile.providerId,
            jti = jti,
            issuer = issuer,
            audience = matchedAudience,
            issuedAtEpochSeconds = iat,
            events = profile.parseEvents(eventsObj, acceptedIssuers),
        )
    }

    private fun extractAudiences(payload: JsonObject): List<String> {
        val aud = payload["aud"] ?: return emptyList()
        return when (aud) {
            is JsonPrimitive -> listOfNotNull(aud.contentOrNull?.takeIf { it.isNotBlank() })
            is JsonArray -> aud.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            else -> emptyList()
        }
    }
}

fun createGoogleRiscProfile(): SecurityEventProviderProfile =
    SecurityEventProviderProfile(
        providerId = GOOGLE_RISC_PROVIDER_ID,
        identityProvider = IdentityProvider.GOOGLE,
        discoveryUrl = GOOGLE_RISC_DISCOVERY_URL,
        defaultIssuer = GOOGLE_RISC_DEFAULT_ISSUER,
        defaultJwksUrl = GOOGLE_RISC_DEFAULT_JWKS_URL,
        acceptedIssuers = setOf("https://accounts.google.com", "accounts.google.com"),
        allowedAlgorithms = setOf(JWSAlgorithm.RS256),
        enforceExpiration = false,
        parseEvents = ::parseGoogleRiscEvents,
    )

private fun extractSubjectId(
    detail: JsonObject,
    acceptedIssuers: Set<String>,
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
        val subjectIss =
            subject["iss"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?.trim()
                ?.trimEnd('/')
        if (subjectIss != null && acceptedIssuers.isNotEmpty() && subjectIss !in acceptedIssuers) return null
    }
    return sub
}

internal fun parseGoogleRiscEvents(
    eventsObj: JsonObject,
    acceptedIssuers: Set<String>,
): List<SecurityEvent> =
    eventsObj.entries.map { (eventType, rawDetail) ->
        val detail = rawDetail as? JsonObject ?: JsonObject(emptyMap())
        parseSingleGoogleRiscEvent(eventType, detail, acceptedIssuers)
    }

private fun parseSingleGoogleRiscEvent(
    eventType: String,
    detail: JsonObject,
    acceptedIssuers: Set<String>,
): SecurityEvent =
    when (eventType) {
        GoogleRiscEventTypes.VERIFICATION -> {
            SecurityEvent.Verification(eventType, detail["state"]?.jsonPrimitive?.contentOrNull)
        }

        GoogleRiscEventTypes.SESSIONS_REVOKED -> {
            SecurityEvent.SessionsRevoked(eventType, requireSubject(eventType, detail, acceptedIssuers))
        }

        GoogleRiscEventTypes.TOKENS_REVOKED -> {
            SecurityEvent.TokensRevoked(eventType, requireSubject(eventType, detail, acceptedIssuers))
        }

        GoogleRiscEventTypes.TOKEN_REVOKED -> {
            parseTokenRevokedEvent(eventType, detail)
        }

        GoogleRiscEventTypes.ACCOUNT_DISABLED -> {
            SecurityEvent.AccountDisabled(
                eventType,
                requireSubject(eventType, detail, acceptedIssuers),
                detail["reason"]?.jsonPrimitive?.contentOrNull,
            )
        }

        GoogleRiscEventTypes.ACCOUNT_ENABLED -> {
            SecurityEvent.AccountEnabled(eventType, requireSubject(eventType, detail, acceptedIssuers))
        }

        GoogleRiscEventTypes.ACCOUNT_CREDENTIAL_CHANGE_REQUIRED -> {
            SecurityEvent.CredentialChangeRequired(eventType, requireSubject(eventType, detail, acceptedIssuers))
        }

        else -> {
            SecurityEvent.Unknown(eventType)
        }
    }

private fun requireSubject(
    eventType: String,
    detail: JsonObject,
    acceptedIssuers: Set<String>,
): String =
    extractSubjectId(detail, acceptedIssuers)
        ?: throw SecurityEventValidationException("invalid_request", "Missing subject for $eventType.")

private fun parseTokenRevokedEvent(
    eventType: String,
    detail: JsonObject,
): SecurityEvent.TokenRevoked {
    val subject = detail["subject"] as? JsonObject
    val tokenType = subject?.get("token_type")?.jsonPrimitive?.contentOrNull
    val alg = subject?.get("token_identifier_alg")?.jsonPrimitive?.contentOrNull
    val token = subject?.get("token")?.jsonPrimitive?.contentOrNull
    if (tokenType.isNullOrBlank() || alg.isNullOrBlank() || token.isNullOrBlank()) {
        throw SecurityEventValidationException("invalid_request", "Missing token subject for $eventType.")
    }
    return SecurityEvent.TokenRevoked(eventType, tokenType, alg, token)
}
