package studio.hypertext.atproto.identity

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Verifies the resolution of `did:web` identifiers into standard DID Documents.
 *
 * This test suite covers the mapping of hostnames and ports to HTTP well-known
 * endpoints, JSON decoding of documents, and error handling for invalid
 * responses, network failures, and document mismatches.
 */
class DidWebResolverTest {
    @Test
    fun `builds well known url`() {
        val resolver = DidWebResolver(mockHttpClient { _ -> HttpStatusCode.OK to """{"id":"did:web:example.com"}""" })

        assertEquals(
            "https://example.com/.well-known/did.json",
            resolver.urlFor(AtprotoDid.require("did:web:example.com")),
        )
    }

    @Test
    fun `decodes port from did web identifier`() {
        val resolver =
            DidWebResolver(mockHttpClient { _ -> HttpStatusCode.OK to """{"id":"did:web:example.com%3A8443"}""" })

        assertEquals(
            "https://example.com:8443/.well-known/did.json",
            resolver.urlFor(AtprotoDid.require("did:web:example.com%3A8443")),
        )
    }

    @Test
    fun `resolves document`(): Unit =
        runTest {
            val resolver =
                DidWebResolver(
                    mockHttpClient { path ->
                        assertEquals("/.well-known/did.json", path)
                        HttpStatusCode.OK to """{"id":"did:web:example.com"}"""
                    },
                )

            val result = resolver.resolve(AtprotoDid.require("did:web:example.com"))

            assertTrue(result.isSuccess)
            assertEquals("did:web:example.com", result.getOrThrow().id.toString())
        }

    @Test
    fun `fails on did mismatch`(): Unit =
        runTest {
            val resolver =
                DidWebResolver(
                    mockHttpClient { _ -> HttpStatusCode.OK to """{"id":"did:web:not-example.com"}""" },
                )

            val result = resolver.resolve(AtprotoDid.require("did:web:example.com"))

            assertTrue(result.isFailure)
            assertFailsWith<DidDocumentMismatchException> {
                result.getOrThrow()
            }
        }

    @Test
    fun `fails on non success status`(): Unit =
        runTest {
            val resolver =
                DidWebResolver(
                    mockHttpClient { _ -> HttpStatusCode.NotFound to """{"error":"missing"}""" },
                )

            val result = resolver.resolve(AtprotoDid.require("did:web:example.com"))

            assertTrue(result.isFailure)
            assertFailsWith<DidResolutionException> {
                result.getOrThrow()
            }
        }

    @Test
    fun `fails on invalid json`(): Unit =
        runTest {
            val resolver =
                DidWebResolver(
                    mockHttpClient { _ -> HttpStatusCode.OK to """{"id":""" },
                )

            val result = resolver.resolve(AtprotoDid.require("did:web:example.com"))

            assertTrue(result.isFailure)
            assertFailsWith<DidResolutionException> {
                result.getOrThrow()
            }
        }
}
