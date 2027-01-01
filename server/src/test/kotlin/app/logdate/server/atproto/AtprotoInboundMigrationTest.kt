@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto

import app.logdate.server.auth.Account
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.routes.xrpcRoutes
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcPrivateKey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.identity.IdentityResolver
import studio.hypertext.atproto.identity.Service
import studio.hypertext.atproto.identity.VerificationMethod
import studio.hypertext.atproto.syntax.Handle
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class AtprotoInboundMigrationTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val did = AtprotoDid.require("did:plc:migrateuserabcdefghijklm")
    private val serverDid = "did:web:logdate.app"
    private val handle = "alice.bsky.social"

    @Test
    fun `createAccount rejects password-only signup and missing bearer token`() =
        testApplication {
            val h = Harness(enabled = true)
            configure(h)

            val noAuth =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","did":"$did","password":"secret"}""")
                }
            assertEquals(HttpStatusCode.BadRequest, noAuth.status)
            assertEquals("InvalidRequest", errorCode(noAuth.bodyAsText()))

            val key = EcPrivateKey.generate(EcCurve.K256)
            val jwt = signServiceAuth(key, iss = did.toString(), aud = serverDid, lxm = "com.atproto.server.createAccount")
            val noDid =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","password":"secret"}""")
                }
            assertEquals(HttpStatusCode.BadRequest, noDid.status)
            assertEquals("InvalidRequest", errorCode(noDid.bodyAsText()))
            assertEquals(null, h.accounts.findByDid(did.toString()))
        }

    @Test
    fun `createAccount rejects when inbound migration is disabled`() =
        testApplication {
            val key = EcPrivateKey.generate(EcCurve.K256)
            val h = Harness(enabled = false, document = didDocFor(did, handle, key))
            configure(h)

            val jwt = signServiceAuth(key, iss = did.toString(), aud = serverDid, lxm = "com.atproto.server.createAccount")
            val response =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals(null, h.accounts.findByDid(did.toString()))
        }

    @Test
    fun `createAccount rejects bad aud lxm iss expired and replayed service-auth jwt`() =
        testApplication {
            val key = EcPrivateKey.generate(EcCurve.K256)
            val otherKey = EcPrivateKey.generate(EcCurve.P256)
            val h = Harness(enabled = true, document = didDocFor(did, handle, key))
            configure(h)

            val now = Clock.System.now().epochSeconds
            val badTokens =
                listOf(
                    "wrong-aud" to
                        signServiceAuth(key, did.toString(), "did:web:other.app", "com.atproto.server.createAccount", now + 60, "j1"),
                    "wrong-lxm" to signServiceAuth(key, did.toString(), serverDid, "com.atproto.repo.createRecord", now + 60, "j2"),
                    "wrong-iss" to
                        signServiceAuth(
                            key,
                            "did:plc:someoneelseabcdefghijklm",
                            serverDid,
                            "com.atproto.server.createAccount",
                            now + 60,
                            "j3",
                        ),
                    "expired" to signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", now - 10, "j4"),
                    "too-long" to signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", now + 3600, "j5"),
                    "wrong-key" to signServiceAuth(otherKey, did.toString(), serverDid, "com.atproto.server.createAccount", now + 60, "j6"),
                    "future-iat" to
                        signServiceAuth(
                            key,
                            did.toString(),
                            serverDid,
                            "com.atproto.server.createAccount",
                            now + 120,
                            "j7",
                            iat = now + 300,
                        ),
                    "malformed" to "not.a.jwt",
                )
            for ((label, token) in badTokens) {
                val response =
                    client.post("/xrpc/com.atproto.server.createAccount") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody("""{"handle":"$handle","did":"$did"}""")
                    }
                assertEquals(HttpStatusCode.BadRequest, response.status, "Expected rejection for $label")
                assertEquals("InvalidRequest", errorCode(response.bodyAsText()), "Expected InvalidRequest for $label")
            }

            // Valid request succeeds once; replaying the same jti fails.
            val validToken = signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", now + 60, "replay-jti")
            val first =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $validToken")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.OK, first.status, first.bodyAsText())

            val replay =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $validToken")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.BadRequest, replay.status)
            assertTrue(replay.bodyAsText().contains("already been used"))
        }

    @Test
    fun `createAccount creates deactivated account with reserved signing key and rejects duplicate did`() =
        testApplication {
            val key = EcPrivateKey.generate(EcCurve.P256)
            val recoveryKey = EcPrivateKey.generate(EcCurve.K256).publicKey.toMultikey()
            val h = Harness(enabled = true, document = didDocFor(did, handle, key))
            configure(h)

            val jwt1 = signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", jti = "create-1")
            val created =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt1")
                    contentType(ContentType.Application.Json)
                    setBody(
                        """
                        {
                          "handle": "$handle",
                          "did": "$did",
                          "email": "alice@example.org",
                          "recoveryKey": "did:key:$recoveryKey"
                        }
                        """.trimIndent(),
                    )
                }
            assertEquals(HttpStatusCode.OK, created.status, created.bodyAsText())
            assertEquals("no-store", created.headers[HttpHeaders.CacheControl])
            val body = json.parseToJsonElement(created.bodyAsText()).jsonObject
            assertEquals(did.toString(), body["did"]?.jsonPrimitive?.content)
            assertEquals(handle, body["handle"]?.jsonPrimitive?.content)
            assertFalse(body["active"]?.jsonPrimitive?.boolean ?: true)
            assertEquals("deactivated", body["status"]?.jsonPrimitive?.content)
            assertFalse(body["emailConfirmed"]?.jsonPrimitive?.boolean ?: true)
            assertTrue(
                body["accessJwt"]
                    ?.jsonPrimitive
                    ?.content
                    .orEmpty()
                    .isNotBlank(),
            )
            assertTrue(
                body["refreshJwt"]
                    ?.jsonPrimitive
                    ?.content
                    .orEmpty()
                    .isNotBlank(),
            )

            val stored = assertNotNull(h.accounts.findByDid(did.toString()))
            assertTrue(stored.isActive)
            assertEquals("did:key:$recoveryKey", stored.plcRecoveryDidKey)
            assertNotNull(stored.signingKeyPublic)
            assertFalse(h.migrationStates.get(stored.id).activated)
            assertNotNull(h.signingKeys.findActiveKey(stored.id))

            val jwt2 = signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", jti = "create-2")
            val duplicate =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt2")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"other.bsky.social","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.Conflict, duplicate.status)
            assertEquals("InvalidRequest", errorCode(duplicate.bodyAsText()))
        }

    @Test
    fun `service-auth verifier rejects missing atproto key and handles existing handle conflicts`() =
        testApplication {
            val key = EcPrivateKey.generate(EcCurve.K256)
            val h = Harness(enabled = true, document = didDocFor(did, handle, key))
            h.accounts.create(
                Account(
                    id = Uuid.random(),
                    username = "existing",
                    displayName = "Existing",
                    did = "did:plc:existingabcdefghijklmnop",
                    handle = handle,
                    createdAt = Clock.System.now(),
                ),
            )
            configure(h)

            val jwt = signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", jti = "dup-handle")
            val conflict =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"$handle","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.Conflict, conflict.status)

            val invalidHandle =
                client.post("/xrpc/com.atproto.server.createAccount") {
                    header(HttpHeaders.Authorization, "Bearer $jwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"bad handle","did":"$did"}""")
                }
            assertEquals(HttpStatusCode.BadRequest, invalidHandle.status)

            val badKeyDoc = DidDocument(id = did, verificationMethod = emptyList())
            val verifier = AtprotoServiceAuthVerifier(StaticIdentityResolver(badKeyDoc))
            val missingKey =
                verifier.verify(
                    signServiceAuth(key, did.toString(), serverDid, "com.atproto.server.createAccount", jti = "mk"),
                    did,
                    serverDid,
                    "com.atproto.server.createAccount",
                )
            assertTrue(missingKey.isFailure)
        }

    @Test
    fun `service-auth verifier handles clock skew and expired replay cleanup`() =
        kotlinx.coroutines.test.runTest {
            val key = EcPrivateKey.generate(EcCurve.K256)
            var now = Instant.fromEpochSeconds(1_800_000_000L)
            val clock =
                object : Clock {
                    override fun now(): Instant = now
                }
            val verifier =
                AtprotoServiceAuthVerifier(
                    identityResolver = StaticIdentityResolver(didDocFor(did, handle, key)),
                    clock = clock,
                    maxReplayEntries = 2,
                )
            val t1 =
                signServiceAuth(
                    key,
                    did.toString(),
                    serverDid,
                    "com.atproto.server.createAccount",
                    now.epochSeconds + 30,
                    "k1",
                    now.epochSeconds,
                )
            val t2 =
                signServiceAuth(
                    key,
                    did.toString(),
                    serverDid,
                    "com.atproto.server.createAccount",
                    now.epochSeconds + 60,
                    "k2",
                    now.epochSeconds,
                )
            val t3 =
                signServiceAuth(
                    key,
                    did.toString(),
                    serverDid,
                    "com.atproto.server.createAccount",
                    now.epochSeconds + 90,
                    "k3",
                    now.epochSeconds,
                )
            assertTrue(verifier.verify(t1, did, serverDid, "com.atproto.server.createAccount").isSuccess)
            assertTrue(verifier.verify(t2, did, serverDid, "com.atproto.server.createAccount").isSuccess)
            assertTrue(verifier.verify(t3, did, serverDid, "com.atproto.server.createAccount").isSuccess)
            now += 120.seconds
            val t4 =
                signServiceAuth(
                    key,
                    did.toString(),
                    serverDid,
                    "com.atproto.server.createAccount",
                    now.epochSeconds + 30,
                    "k1",
                    now.epochSeconds,
                )
            assertTrue(verifier.verify(t4, did, serverDid, "com.atproto.server.createAccount").isSuccess)

            val verified =
                verifier
                    .verify(
                        signServiceAuth(
                            key,
                            did.toString(),
                            serverDid,
                            "com.atproto.server.createAccount",
                            now.epochSeconds + 30,
                            "k-fields",
                            now.epochSeconds,
                        ),
                        did,
                        serverDid,
                        "com.atproto.server.createAccount",
                    ).getOrThrow()
            assertEquals(did, verified.iss)
            assertEquals(serverDid, verified.aud)
            assertEquals("com.atproto.server.createAccount", verified.lxm)
            assertEquals(now.epochSeconds + 30, verified.exp)
            assertEquals("k-fields", verified.jti)
            assertEquals(did, verified.didDocument.id)
        }

    private fun ApplicationTestBuilder.configure(h: Harness) {
        application {
            install(ContentNegotiation) { json(json) }
            routing {
                xrpcRoutes(
                    identityService = h.identityService,
                    accountRepository = h.accounts,
                    atprotoSessionTokenService = h.sessionTokens,
                    inboundMigration = h.inboundMigration,
                )
            }
        }
    }

    private fun errorCode(body: String): String? =
        json
            .parseToJsonElement(body)
            .jsonObject["error"]
            ?.jsonPrimitive
            ?.content

    private fun didDocFor(
        did: AtprotoDid,
        handle: String,
        key: EcPrivateKey,
    ): DidDocument =
        DidDocument(
            id = did,
            alsoKnownAs = listOf("at://$handle"),
            verificationMethod =
                listOf(
                    VerificationMethod(
                        id = "$did#atproto",
                        type = "Multikey",
                        controller = did,
                        publicKeyMultibase = key.publicKey.toMultikey(),
                    ),
                ),
            service = listOf(Service(id = "#atproto_pds", type = "AtprotoPersonalDataServer", serviceEndpoint = "https://bsky.social")),
        )

    private fun signServiceAuth(
        key: EcPrivateKey,
        iss: String,
        aud: String,
        lxm: String,
        exp: Long = Clock.System.now().epochSeconds + 60,
        jti: String? = null,
        iat: Long = Clock.System.now().epochSeconds,
    ): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"${key.curve.jwsAlgorithm}","typ":"JWT"}""".encodeToByteArray())
        val jtiField = if (jti != null) ""","jti":"$jti"""" else ""
        val claims =
            encoder.encodeToString(
                """{"iss":"$iss","aud":"$aud","lxm":"$lxm","iat":$iat,"exp":$exp$jtiField}""".encodeToByteArray(),
            )
        val input = "$header.$claims"
        val sig = encoder.encodeToString(key.signSha256(input.encodeToByteArray()))
        return "$input.$sig"
    }

    private class StaticIdentityResolver(
        private val document: DidDocument,
    ) : IdentityResolver {
        override suspend fun resolveDid(handle: Handle): Result<AtprotoDid> = Result.success(document.id)

        override suspend fun resolveDocument(did: AtprotoDid): Result<DidDocument> = Result.success(document)

        override suspend fun resolveDocument(handle: Handle): Result<DidDocument> = Result.success(document)
    }

    private class Harness(
        enabled: Boolean,
        document: DidDocument? = null,
    ) {
        val accounts = InMemoryAccountRepository()
        val signingKeys = SigningKeyService(InMemorySigningKeyRepository(), "inbound-migration-test-kek")
        val migrationStates = InMemoryAtprotoMigrationStateStore()
        val sessionTokens = AtprotoSessionTokenService(InMemoryAtprotoSessionRepository(), secret = "inbound-migration-secret")
        val identityService =
            AtprotoIdentityService(
                accountRepository = accounts,
                signingKeyService = signingKeys,
                config = AtprotoIdentityConfig(handleDomain = "logdate.app", pdsServiceEndpoint = "https://logdate.app"),
            )
        val resolver: IdentityResolver =
            if (document != null) {
                StaticIdentityResolver(document)
            } else {
                object : IdentityResolver {
                    override suspend fun resolveDid(handle: Handle): Result<AtprotoDid> = Result.failure(IllegalStateException("missing"))

                    override suspend fun resolveDocument(did: AtprotoDid): Result<DidDocument> =
                        Result.failure(IllegalStateException("missing"))

                    override suspend fun resolveDocument(handle: Handle): Result<DidDocument> =
                        Result.failure(IllegalStateException("missing"))
                }
            }
        val inboundMigration =
            AtprotoInboundMigrationService(
                enabled = enabled,
                serviceAuthVerifier = AtprotoServiceAuthVerifier(resolver),
                accountRepository = accounts,
                identityService = identityService,
                signingKeyService = signingKeys,
                migrationStateStore = migrationStates,
                sessionTokenService = sessionTokens,
            )
    }
}
