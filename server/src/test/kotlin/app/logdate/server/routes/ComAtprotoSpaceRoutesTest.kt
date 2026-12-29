@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.AuthV1TestEnvironment
import app.logdate.server.auth.Account
import app.logdate.server.configureAuthV1TestApp
import app.logdate.server.oauth.createDpopProof
import app.logdate.server.oauth.generateP256KeyPair
import app.logdate.server.oauth.publicJwk
import app.logdate.server.space.InMemorySpaceStore
import app.logdate.space.SpaceRef
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class ComAtprotoSpaceRoutesTest {
    @Test
    fun `full CRUD lifecycle createSpace getSpace createRecord getRecord applyWrites listRecords clearRecords`() =
        testApplication {
            val env = configureAuthV1TestApp(personalSpaceEnabled = true)
            val (did, token) = env.owner("spaces-crud")
            val space = SpaceRef.personal(did).uri
            assertTrue(space.startsWith("at:space/"))

            val created =
                client.post("/xrpc/com.atproto.space.createSpace") {
                    bearer(token)
                    json("""{"type":"app.logdate.space.personal","skey":"self"}""")
                }
            assertEquals(HttpStatusCode.OK, created.status)
            assertEquals(space, created.jsonField("uri"))

            val fetched =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(token)
                    parameter("space", space)
                }
            assertEquals(HttpStatusCode.OK, fetched.status)
            assertEquals(0L, fetched.jsonLong("seq"))

            val createRes =
                client.post("/xrpc/com.atproto.space.createRecord") {
                    bearer(token)
                    json(
                        """{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"rec1","record":${sealedEnvelope(
                            fill = 1,
                            version = 2,
                        )}}""",
                    )
                }
            assertEquals(HttpStatusCode.OK, createRes.status)
            val cid1 = createRes.jsonField("cid")
            assertEquals(1L, createRes.jsonLong("seq"))

            // Interoperable read through legacy app.logdate.space.getRecord using legacy URI.
            val legacyRead =
                client.get("/xrpc/app.logdate.space.getRecord") {
                    bearer(token)
                    parameter("space", SpaceRef.personal(did).legacyUri)
                    parameter("rkey", "rec1")
                }
            assertEquals(HttpStatusCode.OK, legacyRead.status)
            assertEquals(cid1, legacyRead.jsonField("cid"))

            // Swap update with matching CID succeeds; stale CID fails with 409 InvalidSwap.
            val staleUpdate =
                client.post("/xrpc/com.atproto.space.applyWrites") {
                    bearer(token)
                    json(
                        """{"space":"$space","writes":[{"${'$'}type":"com.atproto.space.applyWrites#update","collection":"app.logdate.crypto.sealed","rkey":"rec1","swapRecord":"bafkreiaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","value":${sealedEnvelope(
                            fill = 2,
                            version = 2,
                        )}}]}""",
                    )
                }
            assertEquals(HttpStatusCode.Conflict, staleUpdate.status)
            assertEquals("InvalidSwap", staleUpdate.jsonError())

            val updateRes =
                client.post("/xrpc/com.atproto.space.applyWrites") {
                    bearer(token)
                    json(
                        """{"space":"$space","writes":[""" +
                            """{"${'$'}type":"com.atproto.space.applyWrites#update","collection":"app.logdate.crypto.sealed","rkey":"rec1","swapRecord":"$cid1","value":${sealedEnvelope(
                                fill = 2,
                                version = 2,
                            )}},""" +
                            """{"${'$'}type":"com.atproto.space.applyWrites#create","collection":"app.logdate.crypto.sealed","rkey":"rec2","value":${sealedEnvelope(
                                fill = 3,
                                version = 1,
                            )}}""" +
                            """]}""",
                    )
                }
            assertEquals(HttpStatusCode.OK, updateRes.status)
            val results = Json.parseToJsonElement(updateRes.bodyAsText()).jsonObject["results"]!!.jsonArray
            assertEquals(2, results.size)
            val cid1Updated = results[0].jsonObject["cid"]!!.jsonPrimitive.content

            // Duplicate createRecord fails with 409 InvalidSwap.
            val duplicate =
                client.post("/xrpc/com.atproto.space.createRecord") {
                    bearer(token)
                    json(
                        """{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"rec1","record":${sealedEnvelope(
                            fill = 9,
                            version = 2,
                        )}}""",
                    )
                }
            assertEquals(HttpStatusCode.Conflict, duplicate.status)
            assertEquals("InvalidSwap", duplicate.jsonError())

            // Delete rec1 via applyWrites with CAS check.
            val deleteRes =
                client.post("/xrpc/com.atproto.space.applyWrites") {
                    bearer(token)
                    json(
                        """{"space":"$space","writes":[{"${'$'}type":"com.atproto.space.applyWrites#delete","collection":"app.logdate.crypto.sealed","rkey":"rec1","swapRecord":"$cid1Updated"}]}""",
                    )
                }
            assertEquals(HttpStatusCode.OK, deleteRes.status)

            val missing =
                client.get("/xrpc/com.atproto.space.getRecord") {
                    bearer(token)
                    parameter("space", space)
                    parameter("collection", "app.logdate.crypto.sealed")
                    parameter("rkey", "rec1")
                }
            assertEquals(HttpStatusCode.BadRequest, missing.status)
            assertEquals("RecordNotFound", missing.jsonError())

            // listRecords returns both the tombstone (rec1) and live record (rec2).
            val listRes =
                client.get("/xrpc/com.atproto.space.listRecords") {
                    bearer(token)
                    parameter("space", space)
                    parameter("collection", "app.logdate.crypto.sealed")
                    parameter("since", "0")
                    parameter("limit", "10")
                }
            assertEquals(HttpStatusCode.OK, listRes.status)
            val ops = Json.parseToJsonElement(listRes.bodyAsText()).jsonObject["ops"]!!.jsonArray
            assertEquals(2, ops.size)
            assertFalse(ops[0].jsonObject["deleted"]!!.jsonPrimitive.boolean)
            assertEquals("rec2", ops[0].jsonObject["rkey"]!!.jsonPrimitive.content)
            assertTrue(ops[1].jsonObject["deleted"]!!.jsonPrimitive.boolean)
            assertEquals("rec1", ops[1].jsonObject["rkey"]!!.jsonPrimitive.content)

            // authorizeSpaceSync & confirmRegistration.
            val syncAuth =
                client.post("/xrpc/com.atproto.space.authorizeSpaceSync") {
                    bearer(token)
                    json("""{"space":"$space"}""")
                }
            assertEquals(HttpStatusCode.OK, syncAuth.status)
            assertTrue(
                Json
                    .parseToJsonElement(syncAuth.bodyAsText())
                    .jsonObject["authorized"]!!
                    .jsonPrimitive.boolean,
            )

            val confirm =
                client.post("/xrpc/com.atproto.space.confirmRegistration") {
                    bearer(token)
                    json("""{"space":"$space"}""")
                }
            assertEquals(HttpStatusCode.OK, confirm.status)
            assertTrue(
                Json
                    .parseToJsonElement(confirm.bodyAsText())
                    .jsonObject["registered"]!!
                    .jsonPrimitive.boolean,
            )

            // clearRecords deletes remaining live record(s).
            val cleared =
                client.post("/xrpc/com.atproto.space.clearRecords") {
                    bearer(token)
                    json("""{"space":"$space"}""")
                }
            assertEquals(HttpStatusCode.OK, cleared.status)
            assertEquals(
                1,
                Json
                    .parseToJsonElement(cleared.bodyAsText())
                    .jsonObject["deletedCount"]!!
                    .jsonPrimitive.int,
            )
        }

    @Test
    fun `purged tombstone cursor returns CursorTooOld`() =
        testApplication {
            val store = InMemorySpaceStore()
            val env = configureAuthV1TestApp(personalSpaceEnabled = true, spaceStore = store)
            val (did, token) = env.owner("spaces-cursor")
            val space = SpaceRef.personal(did).uri

            client.post("/xrpc/com.atproto.space.createRecord") {
                bearer(token)
                json(
                    """{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"gone","record":${sealedEnvelope(
                        fill = 1,
                        version = 2,
                    )}}""",
                )
            }
            client.post("/xrpc/com.atproto.space.clearRecords") {
                bearer(token)
                json("""{"space":"$space"}""")
            }
            runBlocking {
                store.purge(
                    tombstonesBefore = Clock.System.now() + 1.hours,
                    unreferencedBlobsBefore = Clock.System.now() + 1.hours,
                    deleteObject = {},
                )
            }

            val tooOld =
                client.get("/xrpc/com.atproto.space.listRecords") {
                    bearer(token)
                    parameter("space", space)
                    parameter("since", "1")
                }
            assertEquals(HttpStatusCode.BadRequest, tooOld.status)
            assertEquals("CursorTooOld", tooOld.jsonError())
        }

    @Test
    fun `accepts DPoP OAuth tokens with include authFull or space scopes and rejects others`() =
        testApplication {
            val env = configureAuthV1TestApp(personalSpaceEnabled = true)
            val (did, _) = env.owner("spaces-dpop")
            val (otherDid, otherToken) = env.owner("spaces-other")
            val space = SpaceRef.personal(did).uri

            // Unauthenticated -> 401
            val unauth =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    parameter("space", space)
                }
            assertEquals(HttpStatusCode.Unauthorized, unauth.status)

            // Cross-account access -> RecordNotFound
            val cross =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(otherToken)
                    parameter("space", space)
                }
            assertEquals(HttpStatusCode.BadRequest, cross.status)
            assertEquals("RecordNotFound", cross.jsonError())

            // Check own space works for otherDid too (sanity)
            val otherOwn =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(otherToken)
                    parameter("space", SpaceRef.personal(otherDid).uri)
                }
            assertEquals(HttpStatusCode.OK, otherOwn.status)

            val clientKey = generateP256KeyPair()
            val thumbprint = env.oauthDpopVerifier.jwkThumbprint(publicJwk(clientKey))
            var seq = 0

            suspend fun callWithScope(
                scope: String,
                path: String,
            ): HttpResponse {
                val access =
                    env.oauthAccessTokenService
                        .issueAccessToken(
                            subjectDid = did,
                            clientId = "https://spaces.example/client.json",
                            scope = scope,
                            keyThumbprint = thumbprint,
                        ).token
                val proof =
                    createDpopProof(
                        keyPair = clientKey,
                        method = "GET",
                        htu = "${env.oauthConfig.normalizedResource.trimEnd('/')}$path",
                        nonce = env.oauthNonceService.currentNonce(),
                        ath = env.oauthDpopVerifier.accessTokenHash(access),
                        jti = "com-space-proof-${seq++}",
                    )
                return client.get(path) {
                    parameter("space", space)
                    header(HttpHeaders.Authorization, "DPoP $access")
                    header("DPoP", proof)
                }
            }

            assertEquals(
                HttpStatusCode.OK,
                callWithScope("atproto include:app.logdate.authFull", "/xrpc/com.atproto.space.getSpace").status,
            )
            assertEquals(HttpStatusCode.OK, callWithScope("atproto space", "/xrpc/com.atproto.space.getSpace").status)
            assertEquals(
                HttpStatusCode.OK,
                callWithScope("atproto space:app.logdate.space.personal", "/xrpc/com.atproto.space.getSpace").status,
            )

            val insufficientAtproto = callWithScope("atproto", "/xrpc/com.atproto.space.getSpace")
            assertEquals(HttpStatusCode.Forbidden, insufficientAtproto.status)
            assertEquals("InsufficientScope", insufficientAtproto.jsonError())

            val insufficientGeneric = callWithScope("atproto transition:generic", "/xrpc/com.atproto.space.getSpace")
            assertEquals(HttpStatusCode.Forbidden, insufficientGeneric.status)
            assertEquals("InsufficientScope", insufficientGeneric.jsonError())
        }

    @Test
    fun `blob upload and download round-trip over com atproto space endpoints with Bearer and DPoP`() =
        testApplication {
            val env = configureAuthV1TestApp(personalSpaceEnabled = true)
            val (did, token) = env.owner("spaces-blobs")
            val space = SpaceRef.personal(did).uri
            val payload = ByteArray(1024) { (it % 251).toByte() }

            val uploaded =
                client.post("/xrpc/com.atproto.space.uploadBlob") {
                    bearer(token)
                    parameter("space", space)
                    contentType(ContentType.Application.OctetStream)
                    setBody(payload)
                }
            assertEquals(HttpStatusCode.OK, uploaded.status)
            val cid =
                Json
                    .parseToJsonElement(uploaded.bodyAsText())
                    .jsonObject["blob"]!!
                    .jsonObject["ref"]!!
                    .jsonObject["${'$'}link"]!!
                    .jsonPrimitive.content

            val downloaded =
                client.get("/xrpc/com.atproto.space.getBlob") {
                    bearer(token)
                    parameter("space", space)
                    parameter("cid", cid)
                }
            assertEquals(HttpStatusCode.OK, downloaded.status)
            assertEquals("private, no-store", downloaded.headers[HttpHeaders.CacheControl])
            assertContentEquals(payload, downloaded.bodyAsBytes())

            // Download with DPoP OAuth token carrying space permission.
            val clientKey = generateP256KeyPair()
            val access =
                env.oauthAccessTokenService
                    .issueAccessToken(
                        subjectDid = did,
                        clientId = "https://spaces.example/client.json",
                        scope = "atproto space",
                        keyThumbprint = env.oauthDpopVerifier.jwkThumbprint(publicJwk(clientKey)),
                    ).token
            val proof =
                createDpopProof(
                    keyPair = clientKey,
                    method = "GET",
                    htu = "${env.oauthConfig.normalizedResource.trimEnd('/')}/xrpc/com.atproto.space.getBlob",
                    nonce = env.oauthNonceService.currentNonce(),
                    ath = env.oauthDpopVerifier.accessTokenHash(access),
                    jti = "blob-download-proof",
                )
            val dpopDownload =
                client.get("/xrpc/com.atproto.space.getBlob") {
                    parameter("space", space)
                    parameter("cid", cid)
                    header(HttpHeaders.Authorization, "DPoP $access")
                    header("DPoP", proof)
                }
            assertEquals(HttpStatusCode.OK, dpopDownload.status)
            assertContentEquals(payload, dpopDownload.bodyAsBytes())
        }

    @Test
    fun `returns MethodNotImplemented when personal spaces are disabled`() =
        testApplication {
            val env = configureAuthV1TestApp(personalSpaceEnabled = false)
            val (did, token) = env.owner("spaces-off")
            val res =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(token)
                    parameter("space", SpaceRef.personal(did).uri)
                }
            assertEquals(HttpStatusCode.NotImplemented, res.status)
            assertEquals("MethodNotImplemented", res.jsonError())
        }
}

private fun AuthV1TestEnvironment.owner(username: String): Pair<String, String> =
    runBlocking {
        val saved =
            accountRepository.save(
                Account(id = Uuid.random(), username = username, displayName = username, createdAt = Clock.System.now()),
            )
        val account = atprotoIdentityService.ensureIdentity(saved)
        requireNotNull(account.did) to tokenService.generateAccessToken(account.id.toString())
    }

private fun HttpRequestBuilder.bearer(token: String) {
    header(HttpHeaders.Authorization, "Bearer $token")
}

private fun HttpRequestBuilder.json(body: String) {
    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    setBody(body)
}

private suspend fun HttpResponse.jsonField(key: String): String =
    Json
        .parseToJsonElement(bodyAsText())
        .jsonObject
        .getValue(key)
        .jsonPrimitive.content

private suspend fun HttpResponse.jsonLong(key: String): Long =
    Json
        .parseToJsonElement(bodyAsText())
        .jsonObject
        .getValue(key)
        .jsonPrimitive.long

private suspend fun HttpResponse.jsonError(): String? =
    Json
        .parseToJsonElement(bodyAsText())
        .jsonObject["error"]
        ?.jsonPrimitive
        ?.content

private fun sealedEnvelope(
    fill: Int,
    version: Int,
): String {
    val nonce = Base64.encode(ByteArray(12))
    val ciphertext = Base64.encode(ByteArray(528) { fill.toByte() })
    return """{"${'$'}type":"app.logdate.crypto.sealed","version":$version,"keyId":"abcdefghijklm",""" +
        """"nonce":{"${'$'}bytes":"$nonce"},"ciphertext":{"${'$'}bytes":"$ciphertext"}}"""
}
