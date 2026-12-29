package app.logdate.server.oauth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import studio.hypertext.atproto.syntax.Nsid
import java.util.concurrent.atomic.AtomicInteger
import javax.naming.directory.BasicAttribute
import javax.naming.directory.BasicAttributes
import javax.naming.directory.DirContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class RemoteOAuthPermissionSetResolverTest {
    private class MutableClock(
        var current: Instant = Clock.System.now(),
    ) : Clock {
        override fun now(): Instant = current
    }

    @Test
    fun `bundled permission set resolves locally without DNS or HTTP`() =
        runBlocking<Unit> {
            val dnsCalls = AtomicInteger(0)
            val httpCalls = AtomicInteger(0)
            val resolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                httpCalls.incrementAndGet()
                                respond("", HttpStatusCode.InternalServerError)
                            },
                        ),
                    txtLookup = {
                        dnsCalls.incrementAndGet()
                        emptyList()
                    },
                    hostValidator = { true },
                )

            val resolved = resolver.resolve(Nsid.require("app.logdate.authFull"))

            assertNotNull(resolved)
            assertEquals(0, dnsCalls.get())
            assertEquals(0, httpCalls.get())
        }

    @Test
    fun `resolves remote did plc permission set and caches positive result`() =
        runBlocking<Unit> {
            val dnsCalls = AtomicInteger(0)
            val httpCalls = AtomicInteger(0)
            val nsid = Nsid.require("com.thirdparty.notes.authRead")
            val did = "did:plc:ewvi7nxzyoun6zhxrhs64oiz"
            val pds = "https://pds.thirdparty.com"
            val clock = MutableClock()
            val httpClient =
                HttpClient(
                    MockEngine { request ->
                        httpCalls.incrementAndGet()
                        when {
                            request.url.host == "plc.directory" && request.url.encodedPath.endsWith(did.replace(":", "%3A")) -> {
                                respond(
                                    didDocumentJson(did, pds),
                                    HttpStatusCode.OK,
                                    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                )
                            }

                            request.url.host == "pds.thirdparty.com" &&
                                request.url.encodedPath == "/xrpc/com.atproto.repo.getRecord" &&
                                request.url.parameters["repo"] == did &&
                                request.url.parameters["collection"] == "com.atproto.lexicon.schema" &&
                                request.url.parameters["rkey"] == nsid.value -> {
                                respond(
                                    permissionSetRecordJson(nsid.value),
                                    HttpStatusCode.OK,
                                    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                )
                            }

                            else -> {
                                respond("not found: ${request.url}", HttpStatusCode.NotFound)
                            }
                        }
                    },
                )
            val resolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient = httpClient,
                    txtLookup = { name ->
                        dnsCalls.incrementAndGet()
                        assertEquals("_lexicon.notes.thirdparty.com", name)
                        listOf("did=$did")
                    },
                    hostValidator = { true },
                    clock = clock,
                )

            val first = resolver.resolve(nsid)
            assertNotNull(first)
            assertEquals("Read Third-Party Notes", first.title)
            assertEquals(1, dnsCalls.get())
            assertEquals(2, httpCalls.get())

            // Second lookup hits positive TTL cache.
            val second = resolver.resolve(nsid)
            assertEquals(first, second)
            assertEquals(1, dnsCalls.get())
            assertEquals(2, httpCalls.get())

            // Expire TTL -> refetches.
            clock.current += 11.minutes
            assertNotNull(resolver.resolve(nsid))
            assertEquals(2, dnsCalls.get())
            assertEquals(4, httpCalls.get())
        }

    @Test
    fun `resolves remote did web permission set`() =
        runBlocking<Unit> {
            val nsid = Nsid.require("org.reader.authSync")
            val did = "did:web:reader.org"
            val pds = "https://data.reader.org"
            val resolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                when {
                                    request.url.host == "reader.org" && request.url.encodedPath == "/.well-known/did.json" -> {
                                        respond(
                                            didDocumentJson(did, pds),
                                            HttpStatusCode.OK,
                                            headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                        )
                                    }

                                    request.url.host == "data.reader.org" &&
                                        request.url.encodedPath == "/xrpc/com.atproto.repo.getRecord" &&
                                        request.url.parameters["repo"] == did &&
                                        request.url.parameters["collection"] == "com.atproto.lexicon.schema" &&
                                        request.url.parameters["rkey"] == nsid.value -> {
                                        respond(
                                            permissionSetRecordJson(nsid.value),
                                            HttpStatusCode.OK,
                                            headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                        )
                                    }

                                    else -> {
                                        respond("not found: ${request.url}", HttpStatusCode.NotFound)
                                    }
                                }
                            },
                        ),
                    txtLookup = { listOf("did=$did") },
                    hostValidator = { true },
                )

            assertNotNull(resolver.resolve(nsid))
        }

    @Test
    fun `blocks SSRF targets including private IPs HTTP redirects forbidden domains and oversized bodies`() =
        runBlocking<Unit> {
            val blockedEndpoints =
                listOf(
                    "http://pds.safe.com",
                    "https://127.0.0.1",
                    "https://10.0.0.1",
                    "https://192.168.1.5",
                    "https://169.254.169.254",
                    "https://[::1]",
                    "https://pds.local",
                    "https://pds.internal",
                    "https://user:pass@pds.safe.com",
                    "https://pds.safe.com:8443",
                )
            for ((index, endpoint) in blockedEndpoints.withIndex()) {
                val nsid = Nsid.require("com.blocked$index.authTest")
                val did = "did:plc:blocked$index"
                val pdsCalls = AtomicInteger(0)
                val resolver =
                    RemoteOAuthPermissionSetResolver(
                        httpClient =
                            HttpClient(
                                MockEngine { request ->
                                    if (request.url.host == "plc.directory") {
                                        respond(
                                            didDocumentJson(did, endpoint),
                                            HttpStatusCode.OK,
                                            headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                        )
                                    } else {
                                        pdsCalls.incrementAndGet()
                                        respond(permissionSetRecordJson(nsid.value), HttpStatusCode.OK)
                                    }
                                },
                            ),
                        txtLookup = { listOf("did=$did") },
                        hostValidator = { true },
                    )

                assertNull(resolver.resolve(nsid), "Expected $endpoint to be blocked")
                assertEquals(0, pdsCalls.get(), "Must never contact blocked endpoint $endpoint")
            }

            // Redirect response must be refused (followRedirects = false).
            val redirectNsid = Nsid.require("com.redir.authTest")
            val redirectResolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                if (request.url.host == "plc.directory") {
                                    respond(
                                        "",
                                        HttpStatusCode.Found,
                                        headersOf(HttpHeaders.Location, "https://127.0.0.1/secret"),
                                    )
                                } else {
                                    error("Redirect must not be followed")
                                }
                            },
                        ),
                    txtLookup = { listOf("did=did:plc:redir123") },
                    hostValidator = { true },
                )
            assertNull(redirectResolver.resolve(redirectNsid))

            // Oversized response body rejected.
            val largeNsid = Nsid.require("com.huge.authTest")
            val largeResolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond("{\"padding\":\"${"a".repeat(2048)}\"}", HttpStatusCode.OK)
                            },
                        ),
                    txtLookup = { listOf("did=did:plc:huge123") },
                    hostValidator = { true },
                    maxResponseBytes = 256L,
                )
            assertNull(largeResolver.resolve(largeNsid))

            // Host validator returning false blocks connection.
            val privateDnsNsid = Nsid.require("com.rebind.authTest")
            val httpCalls = AtomicInteger(0)
            val rebindResolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                httpCalls.incrementAndGet()
                                respond("", HttpStatusCode.OK)
                            },
                        ),
                    txtLookup = { listOf("did=did:plc:rebind123") },
                    hostValidator = { false },
                )
            assertNull(rebindResolver.resolve(privateDnsNsid))
            assertEquals(0, httpCalls.get())
        }

    @Test
    fun `rejects invalid permission sets mismatched NSID ambiguous TXT and negative caches failures`() =
        runBlocking<Unit> {
            val clock = MutableClock()
            val dnsCalls = AtomicInteger(0)
            val mismatchNsid = Nsid.require("com.mismatch.authOne")
            val wrongDoc = permissionSetRecordJson("com.other.authTwo")
            val resolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                if (request.url.host == "plc.directory") {
                                    respond(didDocumentJson("did:plc:mis1", "https://pds.mis.com"), HttpStatusCode.OK)
                                } else {
                                    respond(wrongDoc, HttpStatusCode.OK)
                                }
                            },
                        ),
                    txtLookup = {
                        dnsCalls.incrementAndGet()
                        listOf("did=did:plc:mis1")
                    },
                    hostValidator = { true },
                    clock = clock,
                    negativeCacheTtl = 30.seconds,
                )

            assertNull(resolver.resolve(mismatchNsid))
            assertEquals(1, dnsCalls.get())
            // Cached negative result prevents retry within TTL.
            assertNull(resolver.resolve(mismatchNsid))
            assertEquals(1, dnsCalls.get())
            // Retries after negative TTL expires.
            clock.current += 31.seconds
            assertNull(resolver.resolve(mismatchNsid))
            assertEquals(2, dnsCalls.get())

            // Non permission-set record rejected.
            val recordNsid = Nsid.require("com.notset.authOne")
            val nonSetResolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                if (request.url.host == "plc.directory") {
                                    respond(didDocumentJson("did:plc:ns1", "https://pds.ns.com"), HttpStatusCode.OK)
                                } else {
                                    respond(
                                        """{"uri":"at://did:plc:ns1/com.atproto.lexicon.schema/${recordNsid.value}","value":{"lexicon":1,"id":"${recordNsid.value}","defs":{"main":{"type":"record","record":{"type":"object","properties":{}}}}}}""",
                                        HttpStatusCode.OK,
                                    )
                                }
                            },
                        ),
                    txtLookup = { listOf("did=did:plc:ns1") },
                    hostValidator = { true },
                )
            assertNull(nonSetResolver.resolve(recordNsid))

            // Ambiguous multiple did= TXT records rejected.
            val ambiguousResolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient = HttpClient(MockEngine { error("Should not fetch") }),
                    txtLookup = { listOf("did=did:plc:one", "did=did:plc:two") },
                    hostValidator = { true },
                )
            assertNull(ambiguousResolver.resolve(Nsid.require("com.ambig.authOne")))
        }

    @Test
    fun `cache is bounded by entry count and byte budget`() =
        runBlocking<Unit> {
            val clock = MutableClock()
            val dids =
                listOf(
                    "did:plc:ewvi7nxzyoun6zhxrhs64oia",
                    "did:plc:ewvi7nxzyoun6zhxrhs64oib",
                    "did:plc:ewvi7nxzyoun6zhxrhs64oic",
                )
            val dnsIndex = AtomicInteger(0)
            val resolver =
                RemoteOAuthPermissionSetResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                val did =
                                    request.url.encodedPath
                                        .substringAfterLast('/')
                                        .replace("%3A", ":")
                                when {
                                    request.url.host == "plc.directory" -> {
                                        respond(didDocumentJson(did, "https://pds.cache.com"), HttpStatusCode.OK)
                                    }

                                    else -> {
                                        val rkey = request.url.parameters["rkey"]!!
                                        respond(permissionSetRecordJson(rkey), HttpStatusCode.OK)
                                    }
                                }
                            },
                        ),
                    txtLookup = { listOf("did=${dids[dnsIndex.getAndIncrement() % dids.size]}") },
                    hostValidator = { true },
                    clock = clock,
                    maxCacheEntries = 2,
                    maxCacheBytes = 4096,
                )

            assertNotNull(resolver.resolve(Nsid.require("com.cache.authOne")))
            clock.current += 1.seconds
            assertNotNull(resolver.resolve(Nsid.require("com.cache.authTwo")))
            clock.current += 1.seconds
            assertNotNull(resolver.resolve(Nsid.require("com.cache.authThree")))

            assertTrue(resolver.cachedEntryCount() <= 2)
            assertTrue(resolver.cachedByteCount() <= 4096)
        }

    @Test
    fun `authority domain reversal and JNDI TXT decoding work as expected`() =
        runBlocking<Unit> {
            assertEquals("notes.thirdparty.com", lexiconAuthorityDomain(Nsid.require("com.thirdparty.notes.authRead")))
            assertEquals("thirdparty.com", lexiconAuthorityDomain(Nsid.require("com.thirdparty.only")))

            val context =
                io.mockk.mockk<DirContext>(relaxed = true) {
                    io.mockk.every { getAttributes(any<String>(), any<Array<String>>()) } returns
                        BasicAttributes(true).apply {
                            put(
                                BasicAttribute("TXT").apply {
                                    add("\"did=did:plc:abc\" \"123\"")
                                },
                            )
                        }
                }
            val lookup = JndiLexiconTxtLookup(contexts = { context })
            assertEquals(listOf("did=did:plc:abc123"), lookup.records("_lexicon.notes.thirdparty.com"))
        }

    private fun didDocumentJson(
        did: String,
        pdsEndpoint: String,
    ): String = """{"id":"$did","service":[{"id":"#atproto_pds","type":"AtprotoPersonalDataServer","serviceEndpoint":"$pdsEndpoint"}]}"""

    private fun permissionSetRecordJson(nsid: String): String =
        """{"uri":"at://did:plc:x/com.atproto.lexicon.schema/$nsid","value":{"lexicon":1,"id":"$nsid","defs":{"main":{"type":"permission-set","title":"Read Third-Party Notes","detail":"Read public notes.","permissions":[{"type":"permission","resource":"repo","collection":["com.thirdparty.notes.item"],"action":["create"]}]}}}}"""
}
