package app.logdate.space

import app.logdate.lexicon.app.logdate.crypto.Sealed
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import studio.hypertext.atproto.lexicon.data.Bytes
import studio.hypertext.atproto.xrpc.BearerToken
import studio.hypertext.atproto.xrpc.KtorXrpcClient
import studio.hypertext.atproto.xrpc.XrpcAuth
import studio.hypertext.atproto.xrpc.XrpcProtocolException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComAtprotoSpaceDataHomeTest {
    private val space = SpaceRef.personal("did:plc:owner")
    private val sealed = Sealed(ciphertext = Bytes(ByteArray(528)), keyId = "abcdefghijklm", nonce = Bytes(ByteArray(12)), version = 2)
    private val requests = mutableListOf<HttpRequestData>()

    private fun home(
        status: HttpStatusCode,
        body: String,
        contentType: String = "application/json",
    ): ComAtprotoSpaceDataHome = home(status, body.encodeToByteArray(), contentType)

    private fun home(
        status: HttpStatusCode,
        body: ByteArray,
        contentType: String = "application/json",
    ): ComAtprotoSpaceDataHome {
        val http =
            HttpClient(
                MockEngine { request ->
                    requests += request
                    respond(body, status, headersOf(HttpHeaders.ContentType, contentType))
                },
            )
        return ComAtprotoSpaceDataHome(KtorXrpcClient(http, "https://pds.test"), http, "https://pds.test") { BearerToken("token") }
    }

    private fun failingHome(
        auth: XrpcAuth = BearerToken("token"),
        respond: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): ComAtprotoSpaceDataHome {
        val http =
            HttpClient(
                MockEngine { request ->
                    requests += request
                    respond(request)
                },
            )
        return ComAtprotoSpaceDataHome(KtorXrpcClient(http, "https://pds.test"), http, "https://pds.test") { auth }
    }

    private fun HttpRequestData.bodyBytes(): ByteArray = (body as OutgoingContent.ByteArrayContent).bytes()

    @Test
    fun `selectDataHome gates ComAtprotoSpaceDataHome behind betaAccessEnabled and advertised feature`() {
        val http = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
        val xrpc = KtorXrpcClient(http, "https://pds.test")
        assertIs<XrpcDataHome>(
            selectDataHome(xrpc, http, "https://pds.test", setOf(ATPROTO_SPACES_V2_FEATURE), betaAccessEnabled = false) {
                BearerToken("token")
            },
        )
        assertIs<XrpcDataHome>(
            selectDataHome(xrpc, http, "https://pds.test", emptySet(), betaAccessEnabled = true) {
                BearerToken("token")
            },
        )
        assertIs<ComAtprotoSpaceDataHome>(
            selectDataHome(xrpc, http, "https://pds.test", setOf(ATPROTO_SPACES_V2_FEATURE), betaAccessEnabled = true) {
                BearerToken("token")
            },
        )
    }

    @Test
    fun `putRecord with Absent swap calls createRecord using at space URI`() =
        runTest {
            val stored =
                home(HttpStatusCode.OK, """{"uri":"${space.uri}/app.logdate.crypto.sealed/abc","cid":"bafyrec","seq":1}""")
                    .putRecord(space, "abc", sealed, blobs = listOf("bafyblob"), swap = RecordSwap.Absent)
            assertEquals(StoredRecord("abc", "bafyrec", 1, sealed), stored)
            val request = requests.single()
            assertEquals("/xrpc/com.atproto.space.createRecord", request.url.encodedPath)
            assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
            val body = request.bodyBytes().decodeToString()
            assertTrue(""""space":"${space.uri}"""" in body)
            assertTrue(""""collection":"app.logdate.crypto.sealed"""" in body)
            assertTrue(""""rkey":"abc"""" in body)
            assertTrue(""""blobs":["bafyblob"]""" in body)
        }

    @Test
    fun `putRecord with Matching swap calls applyWrites update with swapRecord`() =
        runTest {
            val stored =
                home(
                    HttpStatusCode.OK,
                    """{"results":[{"${'$'}type":"com.atproto.space.applyWrites#updateResult","uri":"${space.uri}/app.logdate.crypto.sealed/abc","cid":"bafynew","seq":2}],"seq":2}""",
                ).putRecord(space, "abc", sealed, swap = RecordSwap.Matching("bafyold"))
            assertEquals(StoredRecord("abc", "bafynew", 2, sealed), stored)
            val request = requests.single()
            assertEquals("/xrpc/com.atproto.space.applyWrites", request.url.encodedPath)
            val body = request.bodyBytes().decodeToString()
            assertTrue(""""${'$'}type":"com.atproto.space.applyWrites#update"""" in body)
            assertTrue(""""swapRecord":"bafyold"""" in body)
        }

    @Test
    fun `deleteRecord calls applyWrites delete and refuses Absent swap`() =
        runTest {
            val seq =
                home(
                    HttpStatusCode.OK,
                    """{"results":[{"${'$'}type":"com.atproto.space.applyWrites#deleteResult","seq":3}],"seq":3}""",
                ).deleteRecord(space, "abc", RecordSwap.Matching("bafynew"))
            assertEquals(3L, seq)
            val body = requests.single().bodyBytes().decodeToString()
            assertEquals("/xrpc/com.atproto.space.applyWrites", requests.single().url.encodedPath)
            assertTrue(""""${'$'}type":"com.atproto.space.applyWrites#delete"""" in body)
            assertTrue(""""swapRecord":"bafynew"""" in body)

            assertFailsWith<IllegalArgumentException> {
                home(HttpStatusCode.OK, """{"results":[],"seq":3}""").deleteRecord(space, "abc", RecordSwap.Absent)
            }
        }

    @Test
    fun `swap conflicts map to DataHomeConflictException`() =
        runTest {
            assertFailsWith<DataHomeConflictException> {
                home(HttpStatusCode.Conflict, """{"error":"InvalidSwap","message":"changed"}""")
                    .putRecord(space, "abc", sealed, swap = RecordSwap.Absent)
            }
            assertFailsWith<DataHomeConflictException> {
                home(HttpStatusCode.Conflict, """{"error":"InvalidSwap","message":"changed"}""")
                    .deleteRecord(space, "abc", RecordSwap.Matching("bafyold"))
            }
        }

    @Test
    fun `getRecord reads stored v2 envelope and maps RecordNotFound to null`() =
        runTest {
            val ciphertext = "AAAA".repeat(176)
            val envelope =
                """{"ciphertext":{"${'$'}bytes":"$ciphertext"},"keyId":"abcdefghijklm",""" +
                    """"nonce":{"${'$'}bytes":"AAAAAAAAAAAAAAAA"},"version":2}"""
            val stored =
                home(
                    HttpStatusCode.OK,
                    """{"uri":"${space.uri}/app.logdate.crypto.sealed/abc","cid":"bafyrec","seq":4,"value":$envelope}""",
                ).getRecord(space, "abc")
            assertEquals(StoredRecord("abc", "bafyrec", 4, sealed), stored)
            assertEquals("/xrpc/com.atproto.space.getRecord", requests.single().url.encodedPath)
            assertEquals(space.uri, requests.single().url.parameters["space"])
            assertEquals("app.logdate.crypto.sealed", requests.single().url.parameters["collection"])
            assertEquals("abc", requests.single().url.parameters["rkey"])

            assertNull(home(HttpStatusCode.BadRequest, """{"error":"RecordNotFound","message":"none"}""").getRecord(space, "missing"))
        }

    @Test
    fun `listChanges reconciles tombstones and detects CursorTooOld`() =
        runTest {
            val page =
                home(
                    HttpStatusCode.OK,
                    """{"ops":[{"rkey":"abc","seq":3,"deleted":true}],"cursor":3,"hasMore":false}""",
                ).listChanges(space, since = 2, limit = 50)
            assertEquals(ChangePage(listOf(RecordChange("abc", 3, true, null, null)), 3, false), page)
            assertEquals("/xrpc/com.atproto.space.listRecords", requests.single().url.encodedPath)
            assertEquals("2", requests.single().url.parameters["since"])
            assertEquals("50", requests.single().url.parameters["limit"])

            assertFailsWith<DataHomeCursorTooOldException> {
                home(HttpStatusCode.BadRequest, """{"error":"CursorTooOld","message":"list again from 0"}""")
                    .listChanges(space, since = 1)
            }
        }

    @Test
    fun `blob upload and download round-trip over com atproto space endpoints`() =
        runTest {
            val payload = byteArrayOf(1, 2, 3, 4)
            val cid =
                home(
                    HttpStatusCode.OK,
                    """{"blob":{"${'$'}type":"blob","ref":{"${'$'}link":"bafyblob"},"mimeType":"application/octet-stream","size":4}}""",
                ).uploadBlob(space, payload)
            assertEquals("bafyblob", cid)
            assertEquals(HttpMethod.Post, requests.single().method)
            assertEquals("/xrpc/com.atproto.space.uploadBlob", requests.single().url.encodedPath)
            assertEquals(space.uri, requests.single().url.parameters["space"])
            assertContentEquals(payload, requests.single().bodyBytes())

            requests.clear()
            val bytes = home(HttpStatusCode.OK, payload, "application/octet-stream").getBlob(space, "bafyblob")
            assertContentEquals(payload, bytes)
            assertEquals("/xrpc/com.atproto.space.getBlob", requests.single().url.encodedPath)
            assertEquals("bafyblob", requests.single().url.parameters["cid"])

            requests.clear()
            val streamedCid =
                home(
                    HttpStatusCode.OK,
                    """{"blob":{"${'$'}type":"blob","ref":{"${'$'}link":"bafystream"},"mimeType":"application/octet-stream","size":4}}""",
                ).uploadBlob(space, payload.size.toLong()) { Buffer().apply { write(payload) } }
            assertEquals("bafystream", streamedCid)
            assertContentEquals(payload, (requests.single().body as OutgoingContent.WriteChannelContent).toByteArray())

            val sink = Buffer()
            val found = home(HttpStatusCode.OK, payload, "application/octet-stream").downloadBlob(space, "bafystream", sink)
            assertTrue(found)
            assertContentEquals(payload, sink.readByteArray())

            assertNull(home(HttpStatusCode.BadRequest, """{"error":"BlobNotFound","message":"none"}""").getBlob(space, "missing"))
        }

    @Test
    fun `server refusal codes map to DataHome exceptions`() =
        runTest {
            val limitedHome =
                failingHome {
                    respond(
                        """{"error":"RateLimitExceeded","message":"slow down"}""",
                        HttpStatusCode.TooManyRequests,
                        headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("12")),
                    )
                }
            val limited = assertFailsWith<DataHomeRateLimitedException> { limitedHome.getRecord(space, "abc") }
            assertEquals(12L, limited.retryAfterSeconds)
            assertEquals(429, assertIs<XrpcProtocolException>(limited.cause).statusCode)

            val quotaHome =
                home(HttpStatusCode.PaymentRequired, """{"error":"QuotaExceeded","message":"full"}""")
            assertFailsWith<DataHomeQuotaExceededException> { quotaHome.putRecord(space, "abc", sealed) }
            assertFailsWith<DataHomeQuotaExceededException> { quotaHome.uploadBlob(space, byteArrayOf(1)) }

            val busyHome =
                failingHome {
                    respond(
                        """{"error":"ServerBusy","message":"busy"}""",
                        HttpStatusCode.ServiceUnavailable,
                        headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("5")),
                    )
                }
            val busy = assertFailsWith<DataHomeBusyException> { busyHome.getBlob(space, "bafyblob") }
            assertEquals(5L, busy.retryAfterSeconds)
        }
}
