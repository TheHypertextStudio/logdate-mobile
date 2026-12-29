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
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
            val createdDto = testJson.decodeFromString<SpaceDescriptorOutput>(created.bodyAsText())
            assertEquals(space, createdDto.space)
            assertEquals(space, createdDto.uri)
            assertEquals(did, createdDto.authority)
            assertEquals("app.logdate.space.personal", createdDto.type)
            assertEquals("self", createdDto.skey)
            assertEquals(0L, createdDto.seq)

            val fetched =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(token)
                    parameter("space", space)
                }
            assertEquals(HttpStatusCode.OK, fetched.status)
            val fetchedDto = testJson.decodeFromString<SpaceDescriptorOutput>(fetched.bodyAsText())
            assertEquals(0L, fetchedDto.seq)

            val createRes =
                client.post("/xrpc/com.atproto.space.createRecord") {
                    bearer(token)
                    json(
                        """{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"rec1","validate":true,"record":${sealedEnvelope(
                            fill = 1,
                            version = 2,
                        )}}""",
                    )
                }
            assertEquals(HttpStatusCode.OK, createRes.status)
            val createDto = testJson.decodeFromString<SpaceCreateRecordOutput>(createRes.bodyAsText())
            assertTrue(createDto.uri.endsWith("/rec1"))
            val cid1 = createDto.cid
            assertEquals(1L, createDto.seq)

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
            val updateDto = testJson.decodeFromString<SpaceApplyWritesOutput>(updateRes.bodyAsText())
            assertEquals(2, updateDto.results.size)
            assertEquals("com.atproto.space.applyWrites#updateResult", updateDto.results[0].type)
            assertNotNull(updateDto.results[0].uri)
            val cid1Updated = assertNotNull(updateDto.results[0].cid)
            assertTrue(updateDto.seq >= 2L)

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
            val liveRead =
                client.get("/xrpc/com.atproto.space.getRecord") {
                    bearer(token)
                    parameter("space", space)
                    parameter("collection", "app.logdate.crypto.sealed")
                    parameter("rkey", "rec2")
                }
            assertEquals(HttpStatusCode.OK, liveRead.status)
            val liveDto = testJson.decodeFromString<SpaceGetRecordOutput>(liveRead.bodyAsText())
            assertTrue(liveDto.uri.endsWith("/rec2"))
            assertTrue(liveDto.cid.isNotBlank())
            assertTrue(liveDto.seq > 0L)
            assertEquals(1L, liveDto.value.version)

            val listRes =
                client.get("/xrpc/com.atproto.space.listRecords") {
                    bearer(token)
                    parameter("space", space)
                    parameter("collection", "app.logdate.crypto.sealed")
                    parameter("since", "0")
                    parameter("limit", "10")
                }
            assertEquals(HttpStatusCode.OK, listRes.status)
            val listDto = testJson.decodeFromString<SpaceListRecordsOutput>(listRes.bodyAsText())
            assertEquals(2, listDto.ops.size)
            assertTrue(listDto.cursor > 0L)
            assertFalse(listDto.hasMore)
            assertFalse(listDto.ops[0].deleted)
            assertEquals("rec2", listDto.ops[0].rkey)
            assertTrue(listDto.ops[0].seq > 0L)
            assertNotNull(listDto.ops[0].cid)
            assertNotNull(listDto.ops[0].value)
            assertTrue(listDto.ops[1].deleted)
            assertEquals("rec1", listDto.ops[1].rkey)
            assertNull(listDto.ops[1].cid)
            assertNull(listDto.ops[1].value)

            // authorizeSpaceSync & confirmRegistration.
            val syncAuth =
                client.post("/xrpc/com.atproto.space.authorizeSpaceSync") {
                    bearer(token)
                    json("""{"space":"$space","audience":"did:plc:sync","scope":"space"}""")
                }
            assertEquals(HttpStatusCode.OK, syncAuth.status)
            val syncDto = testJson.decodeFromString<AuthorizeSpaceSyncOutput>(syncAuth.bodyAsText())
            assertEquals(space, syncDto.space)
            assertEquals(did, syncDto.authority)
            assertTrue(syncDto.authorized)
            assertTrue(syncDto.authorizationId.isNotBlank())
            assertTrue(syncDto.cursor > 0L)
            assertTrue(syncDto.expiresAt.isNotBlank())
            assertTrue(syncDto.maxChangesLimit > 0)

            val confirm =
                client.post("/xrpc/com.atproto.space.confirmRegistration") {
                    bearer(token)
                    json("""{"space":"$space","registrationId":"reg-1","handle":"alice.test"}""")
                }
            assertEquals(HttpStatusCode.OK, confirm.status)
            val confirmDto = testJson.decodeFromString<ConfirmRegistrationOutput>(confirm.bodyAsText())
            assertEquals(space, confirmDto.space)
            assertEquals(did, confirmDto.authority)
            assertTrue(confirmDto.registered)
            assertTrue(confirmDto.confirmedAt.isNotBlank())
            assertTrue(confirmDto.cursor > 0L)

            // clearRecords deletes remaining live record(s).
            val cleared =
                client.post("/xrpc/com.atproto.space.clearRecords") {
                    bearer(token)
                    json("""{"space":"$space"}""")
                }
            assertEquals(HttpStatusCode.OK, cleared.status)
            val clearedDto = testJson.decodeFromString<SpaceClearRecordsOutput>(cleared.bodyAsText())
            assertEquals(1, clearedDto.deletedCount)
            assertTrue(clearedDto.seq > 0L)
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
    fun `rejects third-party OAuth DPoP tokens on every com atproto space route regardless of scope`() =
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

            // Check own space works for otherDid with first-party Bearer token (sanity)
            val otherOwn =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    bearer(otherToken)
                    parameter("space", SpaceRef.personal(otherDid).uri)
                }
            assertEquals(HttpStatusCode.OK, otherOwn.status)

            val clientKey = generateP256KeyPair()
            val thumbprint = env.oauthDpopVerifier.jwkThumbprint(publicJwk(clientKey))
            var seq = 0

            suspend fun dpopHeaders(
                method: String,
                path: String,
                scope: String,
            ): Pair<String, String> {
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
                        method = method,
                        htu = "${env.oauthConfig.normalizedResource.trimEnd('/')}$path",
                        nonce = env.oauthNonceService.currentNonce(),
                        ath = env.oauthDpopVerifier.accessTokenHash(access),
                        jti = "com-space-proof-${seq++}",
                    )
                return access to proof
            }

            suspend fun assertGetRejected(
                path: String,
                scope: String,
                extraParams: Map<String, String> = emptyMap(),
            ) {
                val (access, proof) = dpopHeaders("GET", path, scope)
                val res =
                    client.get(path) {
                        parameter("space", space)
                        extraParams.forEach { (k, v) -> parameter(k, v) }
                        header(HttpHeaders.Authorization, "DPoP $access")
                        header("DPoP", proof)
                    }
                assertEquals(HttpStatusCode.Forbidden, res.status, "$path ($scope) returned ${res.status}")
                assertEquals("Forbidden", res.jsonError(), "$path ($scope)")
            }

            suspend fun assertPostRejected(
                path: String,
                scope: String,
                body: String,
                extraParams: Map<String, String> = emptyMap(),
            ) {
                val (access, proof) = dpopHeaders("POST", path, scope)
                val res =
                    client.post(path) {
                        extraParams.forEach { (k, v) -> parameter(k, v) }
                        header(HttpHeaders.Authorization, "DPoP $access")
                        header("DPoP", proof)
                        json(body)
                    }
                assertEquals(HttpStatusCode.Forbidden, res.status, "$path ($scope) returned ${res.status}")
                assertEquals("Forbidden", res.jsonError(), "$path ($scope)")
            }

            val scopes =
                listOf(
                    "atproto",
                    "atproto transition:generic",
                    "atproto include:app.logdate.authFull",
                    "atproto space",
                    "atproto space:app.logdate.space.personal",
                )
            for (scope in scopes) {
                assertGetRejected("/xrpc/com.atproto.space.getSpace", scope)
            }

            val privilegedScope = "atproto include:app.logdate.authFull space space:app.logdate.space.personal"
            assertGetRejected("/xrpc/com.atproto.space.getRecord", privilegedScope, mapOf("rkey" to "rec1"))
            assertGetRejected("/xrpc/com.atproto.space.listRecords", privilegedScope)
            assertGetRejected(
                "/xrpc/com.atproto.space.getBlob",
                privilegedScope,
                mapOf("cid" to "bafkreiaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
            )
            assertPostRejected("/xrpc/com.atproto.space.createSpace", privilegedScope, """{"space":"$space"}""")
            assertPostRejected(
                "/xrpc/com.atproto.space.createRecord",
                privilegedScope,
                """{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"rec1","record":${sealedEnvelope(1, 2)}}""",
            )
            assertPostRejected("/xrpc/com.atproto.space.applyWrites", privilegedScope, """{"space":"$space","writes":[]}""")
            assertPostRejected("/xrpc/com.atproto.space.clearRecords", privilegedScope, """{"space":"$space"}""")
            assertPostRejected("/xrpc/com.atproto.space.authorizeSpaceSync", privilegedScope, """{"space":"$space"}""")
            assertPostRejected("/xrpc/com.atproto.space.confirmRegistration", privilegedScope, """{"space":"$space"}""")
            assertPostRejected(
                "/xrpc/com.atproto.space.uploadBlob",
                privilegedScope,
                "abc",
                mapOf("space" to space),
            )
        }

    @Test
    fun `blob upload and download round-trip over com atproto space endpoints with Bearer`() =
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

    @Test
    fun `error paths return InvalidRecord, RecordTooLarge, LengthRequired, BlobTooLarge, and DPoP AuthRequired`() =
        testApplication {
            val env = configureAuthV1TestApp(personalSpaceEnabled = true, spaceMaxBlobBytes = 1024)
            val (did, token) = env.owner("spaces-errors")
            val space = SpaceRef.personal(did).uri

            val badRecord =
                client.post("/xrpc/com.atproto.space.createRecord") {
                    bearer(token)
                    json("""{"space":"$space","collection":"app.logdate.crypto.sealed","rkey":"bad","record":{"bad":true}}""")
                }
            assertEquals(HttpStatusCode.BadRequest, badRecord.status)
            assertEquals("InvalidRecord", badRecord.jsonError())

            val oversized =
                client.post("/xrpc/com.atproto.space.createSpace") {
                    bearer(token)
                    json("""{"space":"${"x".repeat(20_000)}"}""")
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, oversized.status)
            assertEquals("RecordTooLarge", oversized.jsonError())

            val missingLength =
                client.post("/xrpc/com.atproto.space.uploadBlob") {
                    bearer(token)
                    parameter("space", space)
                    setBody(
                        object : OutgoingContent.WriteChannelContent() {
                            override val contentType: ContentType = ContentType.Application.OctetStream
                            override val contentLength: Long? = null

                            override suspend fun writeTo(channel: ByteWriteChannel) {
                                channel.writeFully(ByteArray(64))
                            }
                        },
                    )
                }
            assertEquals(HttpStatusCode.LengthRequired, missingLength.status)

            val oversizedBlob =
                client.post("/xrpc/com.atproto.space.uploadBlob") {
                    bearer(token)
                    parameter("space", space)
                    contentType(ContentType.Application.OctetStream)
                    setBody(ByteArray(1025))
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, oversizedBlob.status)
            assertEquals("BlobTooLarge", oversizedBlob.jsonError())

            val badDpop =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    parameter("space", space)
                    header(HttpHeaders.Authorization, "DPoP invalid-token")
                }
            assertEquals(HttpStatusCode.Unauthorized, badDpop.status)
            assertTrue(badDpop.headers[HttpHeaders.WWWAuthenticate]?.startsWith("DPoP") == true)

            val badDpopWithProof =
                client.get("/xrpc/com.atproto.space.getSpace") {
                    parameter("space", space)
                    header(HttpHeaders.Authorization, "DPoP invalid-token")
                    header("DPoP", "not-a-jwt")
                }
            assertEquals(HttpStatusCode.Unauthorized, badDpopWithProof.status)

            // Exercise optional request/response DTO accessors and default constructors.
            val createInput = CreateSpaceInput()
            assertNull(createInput.type)
            val recInput = SpaceCreateRecordInput(space = space, rkey = "r", record = testJson.parseToJsonElement("{}").jsonObject)
            assertNull(recInput.validate)
            val batchInput = SpaceApplyWritesInput(space = space, writes = emptyList(), validate = false)
            assertEquals(false, batchInput.validate)
            val authInput = AuthorizeSpaceSyncInput(space = space, audience = "did:plc:aud", scope = "space")
            assertEquals("did:plc:aud", authInput.audience)
            assertEquals("space", authInput.scope)
            val regInput = ConfirmRegistrationInput(space = space, registrationId = "r1", handle = "h.test")
            assertEquals("r1", regInput.registrationId)
            assertEquals("h.test", regInput.handle)
            val op = SpaceListOpOutput(rkey = "r", seq = 1L, deleted = true)
            assertNull(op.cid)
        }
}

private val testJson = Json { ignoreUnknownKeys = true }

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
