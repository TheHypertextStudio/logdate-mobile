package studio.hypertext.atproto.xrpc

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import studio.hypertext.atproto.syntax.Nsid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Integration tests for the Ktor-based XRPC client implementation.
 *
 * This suite validates the transformation of XRPC queries and procedures into
 * standard HTTP requests using Ktor's [HttpClient]. Key areas of focus include:
 * - Proper construction of GET and POST requests, including URL parameters and headers.
 * - Accurate serialization and deserialization of request/response bodies.
 * - Comprehensive error mapping from HTTP-level failures to XRPC-specific exceptions.
 * - Support for various authentication mechanisms, such as Bearer tokens.
 */
class KtorXrpcClientTest {
    @Test
    fun `query builds get request and decodes json`(): Unit =
        runTest {
            val client =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                assertEquals(HttpMethod.Get, request.method)
                                assertEquals("/xrpc/com.atproto.identity.resolveHandle", request.url.encodedPath)
                                assertEquals("alice.test", request.url.parameters["handle"])
                                respond(
                                    content = """{"did":"did:plc:ewvi7nxzyoun6zhxrhs64oiz"}""",
                                    status = HttpStatusCode.OK,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType,
                                            ContentType.Application.Json.toString(),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val response: ResolveHandleResponse =
                client.query(Nsid.require("com.atproto.identity.resolveHandle")) {
                    queryParameter("handle", "alice.test")
                }

            assertEquals("did:plc:ewvi7nxzyoun6zhxrhs64oiz", response.did)
        }

    @Test
    fun `procedure adds bearer authorization`(): Unit =
        runTest {
            val client =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                assertEquals(HttpMethod.Post, request.method)
                                assertEquals("Bearer token-123", request.headers[HttpHeaders.Authorization])
                                assertEquals("header-value", request.headers["X-Test"])
                                respond(
                                    content = """{"ok":true}""",
                                    status = HttpStatusCode.OK,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType,
                                            ContentType.Application.Json.toString(),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val response: ProcedureResponse =
                client.procedure(
                    nsid = Nsid.require("com.example.rpc.createThing"),
                    body = CreateThingRequest("hello"),
                ) {
                    auth = BearerToken("token-123")
                    header("X-Test", "header-value")
                }

            assertEquals(true, response.ok)
        }

    @Test
    fun `maps protocol errors`(): Unit =
        runTest {
            val client =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = """{"error":"InvalidRequest","message":"missing handle"}""",
                                    status = HttpStatusCode.BadRequest,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType,
                                            ContentType.Application.Json.toString(),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val exception =
                assertFailsWith<XrpcProtocolException> {
                    client.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }

            assertEquals(400, exception.statusCode)
            assertEquals("InvalidRequest", exception.error)
            assertEquals("missing handle", exception.errorMessage)
            assertNull(exception.retryAfterSeconds)
        }

    @Test
    fun `a protocol error carries the seconds from Retry-After`(): Unit =
        runTest {
            fun client(retryAfter: String) =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = """{"error":"RateLimitExceeded","message":"Too many requests"}""",
                                    status = HttpStatusCode.TooManyRequests,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                                            HttpHeaders.RetryAfter to listOf(retryAfter),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )
            val nsid = Nsid.require("com.atproto.identity.resolveHandle")

            val limited = assertFailsWith<XrpcProtocolException> { client("12").query<ResolveHandleResponse>(nsid) }
            assertEquals(429, limited.statusCode)
            assertEquals("RateLimitExceeded", limited.error)
            assertEquals(12L, limited.retryAfterSeconds)
            val dated =
                assertFailsWith<XrpcProtocolException> {
                    client("Wed, 21 Oct 2026 07:28:00 GMT").query<ResolveHandleResponse>(nsid)
                }
            assertNull(dated.retryAfterSeconds, "an HTTP date isn't a number of seconds")
        }

    @Test
    fun `a rate-limited answer carries the server's Retry-After seconds`(): Unit =
        runTest {
            val client =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = """{"error":"RateLimitExceeded","message":"slow down"}""",
                                    status = HttpStatusCode.TooManyRequests,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                                            HttpHeaders.RetryAfter to listOf("42"),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val exception =
                assertFailsWith<XrpcProtocolException> {
                    client.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }

            assertEquals(429, exception.statusCode)
            assertEquals(42L, exception.retryAfterSeconds)
        }

    @Test
    fun `a Retry-After that isn't a number of seconds is left out`(): Unit =
        runTest {
            val client =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = "",
                                    status = HttpStatusCode.ServiceUnavailable,
                                    headers = headersOf(HttpHeaders.RetryAfter, "Wed, 21 Oct 2026 07:28:00 GMT"),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val exception =
                assertFailsWith<XrpcProtocolException> {
                    client.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }

            assertEquals(null, exception.retryAfterSeconds)
        }

    @Test
    fun `maps transport serialization and plain text protocol failures`(): Unit =
        runTest {
            val transportClient =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                error("socket down")
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val transportException =
                assertFailsWith<XrpcTransportException> {
                    transportClient.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }
            assertEquals("XRPC request failed", transportException.message)

            val serializationClient =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = """{"missingDid":true}""",
                                    status = HttpStatusCode.OK,
                                    headers =
                                        headersOf(
                                            HttpHeaders.ContentType,
                                            ContentType.Application.Json.toString(),
                                        ),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val serializationException =
                assertFailsWith<XrpcSerializationException> {
                    serializationClient.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }
            assertEquals("Failed to decode XRPC response", serializationException.message)

            val protocolClient =
                KtorXrpcClient(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = "Unauthorized",
                                    status = HttpStatusCode.Unauthorized,
                                    headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Plain.toString()),
                                )
                            },
                        ),
                    baseUrl = "https://example.com",
                )

            val protocolException =
                assertFailsWith<XrpcProtocolException> {
                    protocolClient.query<ResolveHandleResponse>(Nsid.require("com.atproto.identity.resolveHandle"))
                }

            assertEquals(401, protocolException.statusCode)
            assertEquals(null, protocolException.error)
            assertEquals(null, protocolException.errorMessage)
        }
}

@Serializable
private data class ResolveHandleResponse(
    val did: String,
)

@Serializable
private data class CreateThingRequest(
    val title: String,
)

@Serializable
private data class ProcedureResponse(
    val ok: Boolean,
)
