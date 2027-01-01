@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.auth.AccessCheck
import app.logdate.server.auth.AccessTokenVerifier
import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountIdentity
import app.logdate.server.auth.GOOGLE_RISC_PROVIDER_ID
import app.logdate.server.auth.GoogleRiscEventTypes
import app.logdate.server.auth.IdentityProvider
import app.logdate.server.auth.InMemoryAccountIdentityRepository
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.auth.InMemorySecurityEventRepository
import app.logdate.server.auth.JwtTokenService
import app.logdate.server.auth.SECURITY_EVENTS_WEBHOOK_BASE_PATH
import app.logdate.server.auth.SecurityEventDiscoveryConfig
import app.logdate.server.auth.SecurityEventKeyProvider
import app.logdate.server.auth.SecurityEventService
import app.logdate.server.auth.SecurityEventTokenVerifier
import app.logdate.server.auth.createGoogleRiscProfile
import app.logdate.server.devices.DeviceLinkCode
import app.logdate.server.devices.DeviceSessionGuard
import app.logdate.server.devices.DeviceSessionLimits
import app.logdate.server.devices.InMemoryDeviceSessionRepository
import app.logdate.server.devices.NewDeviceSession
import app.logdate.server.oauth.OAuthGrantRevoker
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

class SecurityEventRoutesTest {
    private val clientId = "123456-logdate.apps.googleusercontent.com"

    private fun generateKey(kid: String) =
        RSAKeyGenerator(2048)
            .keyID(kid)
            .algorithm(JWSAlgorithm.RS256)
            .generate()

    private fun signSet(
        rsaKey: com.nimbusds.jose.jwk.RSAKey,
        claims: Map<String, Any>,
    ): String {
        val builder = JWTClaimsSet.Builder()
        for ((k, v) in claims) builder.claim(k, v)
        val jwt = SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.keyID).build(), builder.build())
        jwt.sign(RSASSASigner(rsaKey.toPrivateKey()))
        return jwt.serialize()
    }

    @Test
    fun `sessions-revoked revokes sessions and deduplicates by provider and jti while unknown provider returns 404`() =
        testApplication {
            val key = generateKey("kid-1")
            val accountId = Uuid.random()
            val did = "did:plc:logdate123"
            val now = Clock.System.now()
            val nowMs = now.toEpochMilliseconds()

            val accountRepo = InMemoryAccountRepository()
            accountRepo.save(Account(id = accountId, username = "alice", displayName = "Alice", did = did, createdAt = now))
            val identityRepo = InMemoryAccountIdentityRepository()
            identityRepo.save(
                AccountIdentity(
                    id = Uuid.random(),
                    accountId = accountId,
                    provider = IdentityProvider.GOOGLE,
                    providerSubject = "google-sub-alice",
                    email = "alice@example.com",
                    emailVerified = true,
                    createdAt = now,
                ),
            )

            val deviceRepo = InMemoryDeviceSessionRepository()
            val limits = DeviceSessionLimits(maxActiveSessions = 5, maxCodesPerHour = 5)
            deviceRepo.createLinkCode(DeviceLinkCode("hash-1", accountId.toJavaUuid(), nowMs, nowMs + 60_000), limits)
            deviceRepo.redeemLinkCode(
                "hash-1",
                NewDeviceSession(java.util.UUID.randomUUID(), "Phone", "android", nowMs, nowMs + 600_000),
                limits,
            )

            var oauthRevocations = 0
            val revoker =
                OAuthGrantRevoker { subjectDid ->
                    if (subjectDid == did) oauthRevocations += 1
                    1
                }

            val secRepo = InMemorySecurityEventRepository()
            val tokenService = JwtTokenService("test-secret-for-security-events-logdate-12345")
            val oldAccessToken = tokenService.generateAccessToken(accountId.toString(), did)

            val profile = createGoogleRiscProfile()
            val verifier =
                SecurityEventTokenVerifier(
                    profile = profile,
                    allowedClientIds = setOf(clientId),
                    keyProvider =
                        SecurityEventKeyProvider(
                            defaultDiscovery = SecurityEventDiscoveryConfig(profile.defaultIssuer, profile.defaultJwksUrl),
                            discoveryLoader = { SecurityEventDiscoveryConfig(profile.defaultIssuer, profile.defaultJwksUrl) },
                            jwksLoader = { JWKSet(key.toPublicJWK()) },
                        ),
                )
            val service =
                SecurityEventService(
                    verifiersByProvider = mapOf(GOOGLE_RISC_PROVIDER_ID to verifier),
                    securityEventRepository = secRepo,
                    accountIdentityRepository = identityRepo,
                    accountRepository = accountRepo,
                    deviceSessionRepository = deviceRepo,
                    oauthGrantRevoker = revoker,
                    clock = { now + 5.seconds },
                )

            application {
                install(ContentNegotiation) { json() }
                routing { securityEventRoutes(service) }
            }

            assertEquals(
                HttpStatusCode.NotFound,
                client
                    .post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/unknown") {
                        header(HttpHeaders.ContentType, "application/secevent+jwt")
                        setBody("ignored")
                    }.status,
            )

            val setJwt =
                signSet(
                    key,
                    mapOf(
                        "iss" to "https://accounts.google.com/",
                        "aud" to clientId,
                        "iat" to 1_500_000_000L,
                        "exp" to 1_500_000_001L,
                        "jti" to "jti-sessions-1",
                        "events" to
                            mapOf(
                                GoogleRiscEventTypes.SESSIONS_REVOKED to
                                    mapOf(
                                        "subject" to
                                            mapOf(
                                                "subject_type" to "iss-sub",
                                                "iss" to "https://accounts.google.com",
                                                "sub" to "google-sub-alice",
                                            ),
                                    ),
                            ),
                    ),
                )

            val res1 =
                client.post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/google") {
                    header(HttpHeaders.ContentType, "application/secevent+jwt")
                    setBody(setJwt)
                }
            assertEquals(HttpStatusCode.Accepted, res1.status)
            assertEquals(1, oauthRevocations)
            assertTrue(deviceRepo.listActive(accountId.toJavaUuid(), nowMs + 5_000).isEmpty())

            val accessVerifier = AccessTokenVerifier(tokenService, DeviceSessionGuard.Disabled, secRepo)
            assertIs<AccessCheck.SessionRevoked>(accessVerifier.verify(oldAccessToken, allowSyncScope = false))

            val res2 =
                client.post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/google") {
                    header(HttpHeaders.ContentType, "application/secevent+jwt")
                    setBody(setJwt)
                }
            assertEquals(HttpStatusCode.Accepted, res2.status)
            assertEquals(1, oauthRevocations)
        }

    @Test
    fun `account-disabled toggles provider-scoped hold and bad aud returns 400`() =
        testApplication {
            val key = generateKey("kid-2")
            val secRepo = InMemorySecurityEventRepository()
            val profile = createGoogleRiscProfile()
            val verifier =
                SecurityEventTokenVerifier(
                    profile = profile,
                    allowedClientIds = setOf(clientId),
                    keyProvider =
                        SecurityEventKeyProvider(
                            defaultDiscovery = SecurityEventDiscoveryConfig(profile.defaultIssuer, profile.defaultJwksUrl),
                            discoveryLoader = { SecurityEventDiscoveryConfig(profile.defaultIssuer, profile.defaultJwksUrl) },
                            jwksLoader = { JWKSet(key.toPublicJWK()) },
                        ),
                )
            val service =
                SecurityEventService(
                    verifiersByProvider = mapOf(GOOGLE_RISC_PROVIDER_ID to verifier),
                    securityEventRepository = secRepo,
                    accountIdentityRepository = InMemoryAccountIdentityRepository(),
                    accountRepository = InMemoryAccountRepository(),
                    deviceSessionRepository = InMemoryDeviceSessionRepository(),
                )

            application {
                install(ContentNegotiation) { json() }
                routing { securityEventRoutes(service) }
            }

            val disableJwt =
                signSet(
                    key,
                    mapOf(
                        "iss" to "https://accounts.google.com",
                        "aud" to clientId,
                        "iat" to 1_700_000_000L,
                        "jti" to "jti-disable-1",
                        "events" to
                            mapOf(
                                GoogleRiscEventTypes.ACCOUNT_DISABLED to
                                    mapOf(
                                        "subject" to
                                            mapOf(
                                                "subject_type" to "iss-sub",
                                                "iss" to "https://accounts.google.com",
                                                "sub" to "google-sub-bob",
                                            ),
                                        "reason" to "hijacking",
                                    ),
                            ),
                    ),
                )
            assertEquals(
                HttpStatusCode.Accepted,
                client
                    .post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/google") {
                        header(HttpHeaders.ContentType, "application/secevent+jwt")
                        setBody(disableJwt)
                    }.status,
            )
            assertTrue(secRepo.isProviderIdentityDisabled("google", "google-sub-bob"))
            assertFalse(secRepo.isProviderIdentityDisabled("apple", "google-sub-bob"))

            val enableJwt =
                signSet(
                    key,
                    mapOf(
                        "iss" to "https://accounts.google.com",
                        "aud" to clientId,
                        "iat" to 1_700_000_100L,
                        "jti" to "jti-enable-1",
                        "events" to
                            mapOf(
                                GoogleRiscEventTypes.ACCOUNT_ENABLED to
                                    mapOf(
                                        "subject" to
                                            mapOf(
                                                "subject_type" to "iss-sub",
                                                "iss" to "https://accounts.google.com",
                                                "sub" to "google-sub-bob",
                                            ),
                                    ),
                            ),
                    ),
                )
            assertEquals(
                HttpStatusCode.Accepted,
                client
                    .post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/google") {
                        header(HttpHeaders.ContentType, "application/secevent+jwt")
                        setBody(enableJwt)
                    }.status,
            )
            assertFalse(secRepo.isProviderIdentityDisabled("google", "google-sub-bob"))

            val wrongAudJwt =
                signSet(
                    key,
                    mapOf(
                        "iss" to "https://accounts.google.com",
                        "aud" to "wrong-client.apps.googleusercontent.com",
                        "iat" to 1_700_000_200L,
                        "jti" to "jti-bad-aud",
                        "events" to mapOf(GoogleRiscEventTypes.VERIFICATION to mapOf("state" to "ok")),
                    ),
                )
            assertEquals(
                HttpStatusCode.BadRequest,
                client
                    .post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/google") {
                        header(HttpHeaders.ContentType, ContentType.parse("application/secevent+jwt").toString())
                        setBody(wrongAudJwt)
                    }.status,
            )
        }
}
