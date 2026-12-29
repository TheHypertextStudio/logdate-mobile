package app.logdate.server.atproto.migration

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.plc.PlcService
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KtorBlueskySourcePdsClientTest {
    private val did = AtprotoDid.require("did:plc:mockpdsuserabcdefghijklm")
    private val origin = "https://bsky.social"

    @Test
    fun `source pds client performs session repo blob and plc calls`() =
        runTest {
            val carBytes = byteArrayOf(1, 2, 3, 4)
            val blobBytes = byteArrayOf(9, 8, 7)
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/xrpc/com.atproto.server.createSession" -> {
                            respond(
                                """{"accessJwt":"acc","refreshJwt":"ref","did":"$did","handle":"alice.bsky.social"}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/xrpc/com.atproto.sync.getRepoStatus" -> {
                            respond(
                                """{"active":true,"rev":"3m4krev"}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/xrpc/com.atproto.sync.listBlobs" -> {
                            val cursor = request.url.parameters["cursor"]
                            val body =
                                if (cursor == null) {
                                    """{"cursor":"p2","cids":["bafy1"]}"""
                                } else {
                                    """{"cids":["bafy2"]}"""
                                }
                            respond(
                                body,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/xrpc/com.atproto.sync.getRepo" -> {
                            respond(
                                carBytes,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/vnd.ipld.car"),
                            )
                        }

                        "/xrpc/com.atproto.sync.getBlob" -> {
                            respond(
                                blobBytes,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "image/jpeg"),
                            )
                        }

                        "/xrpc/com.atproto.identity.requestPlcOperationSignature" -> {
                            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
                        }

                        "/xrpc/com.atproto.identity.signPlcOperation" -> {
                            respond(
                                """
                                {
                                  "operation": {
                                    "type": "plc_operation",
                                    "prev": "bafyprev",
                                    "rotationKeys": ["did:key:z1"],
                                    "verificationMethods": {"atproto": "did:key:z1"},
                                    "alsoKnownAs": ["at://alice.bsky.social"],
                                    "services": {"atproto_pds": {"type": "AtprotoPersonalDataServer", "endpoint": "https://logdate.app"}},
                                    "sig": "sig1"
                                  }
                                }
                                """.trimIndent(),
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/xrpc/com.atproto.server.deactivateAccount" -> {
                            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
                        }

                        "/xrpc/com.atproto.server.deleteSession" -> {
                            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
                        }

                        else -> {
                            respond("not found", HttpStatusCode.NotFound)
                        }
                    }
                }

            val client = KtorBlueskySourcePdsClient(HttpClient(engine))
            val session = client.createSession(origin, "alice.bsky.social", "app-pw")
            assertEquals(did, session.did)
            assertTrue(session.toString().contains("[REDACTED]"))

            val status = client.getRepoStatus(origin, session.accessJwt, did)
            assertTrue(status.active)
            assertEquals("3m4krev", status.rev)

            val blobs = client.listBlobs(origin, did)
            assertEquals(listOf("bafy1", "bafy2"), blobs)

            assertContentEquals(carBytes, client.downloadRepoCar(origin, session.accessJwt, did, 100L))
            assertFailsWith<MigrationQuotaExceededException> {
                client.downloadRepoCar(origin, session.accessJwt, did, 2L)
            }

            val blob = client.downloadBlob(origin, did, "bafy1", 100L)
            assertEquals("image/jpeg", blob.contentType)
            assertContentEquals(blobBytes, blob.bytes)
            assertFailsWith<MigrationQuotaExceededException> {
                client.downloadBlob(origin, did, "bafy1", 1L)
            }

            client.requestPlcOperationSignature(origin, session.accessJwt)
            val signed =
                client.signPlcOperation(
                    pdsUrl = origin,
                    accessJwt = session.accessJwt,
                    plcToken = "tok",
                    rotationKeys = listOf("did:key:z1"),
                    alsoKnownAs = listOf("at://alice.bsky.social"),
                    verificationMethods = mapOf("atproto" to "did:key:z1"),
                    services = mapOf("atproto_pds" to PlcService("AtprotoPersonalDataServer", "https://logdate.app")),
                )
            assertEquals("sig1", signed.sig)
            client.deactivateAccount(origin, session.accessJwt)
            client.deleteSession(origin, requireNotNull(session.refreshJwt))
        }

    @Test
    fun `source pds client maps upstream errors cleanly`() =
        runTest {
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/xrpc/com.atproto.server.createSession" -> respond("bad", HttpStatusCode.Unauthorized)
                        "/xrpc/com.atproto.identity.requestPlcOperationSignature" -> respond("no", HttpStatusCode.Forbidden)
                        "/xrpc/com.atproto.identity.signPlcOperation" -> respond("bad token", HttpStatusCode.BadRequest)
                        "/xrpc/com.atproto.server.deactivateAccount" -> respond("boom", HttpStatusCode.InternalServerError)
                        "/xrpc/com.atproto.sync.getRepo" -> respond("boom", HttpStatusCode.InternalServerError)
                        "/xrpc/com.atproto.sync.getBlob" -> respond("boom", HttpStatusCode.NotFound)
                        else -> respond("bad", HttpStatusCode.InternalServerError)
                    }
                }
            val client = KtorBlueskySourcePdsClient(HttpClient(engine))
            assertFailsWith<MigrationAuthFailedException> { client.createSession(origin, "a", "b") }
            assertFailsWith<MigrationAuthFailedException> { client.requestPlcOperationSignature(origin, "a") }
            assertFailsWith<MigrationConfirmationFailedException> {
                client.signPlcOperation(origin, "a", "tok", emptyList(), emptyList(), emptyMap(), emptyMap())
            }
            assertFailsWith<MigrationUpstreamException> { client.deactivateAccount(origin, "a") }
            assertFailsWith<MigrationUpstreamException> { client.downloadRepoCar(origin, "a", did, 100L) }
            assertFailsWith<MigrationUpstreamException> { client.downloadBlob(origin, did, "bafy", 100L) }
            assertTrue(client.getRepoStatus(origin, "a", did).active)
            assertTrue(client.listBlobs(origin, did).isEmpty())
        }
}
