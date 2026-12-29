@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto.migration

import app.logdate.server.beta.AccountBetaFeature
import app.logdate.server.config.RuntimeProfile
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi

class BlueskyMigrationValidationTest {
    @Test
    fun `config defaults are disabled and loopback is blocked in production`() {
        val defaults = BlueskyMigrationConfig.fromEnvironment(readEnv = { null })
        assertFalse(defaults.enabled)
        assertEquals(50L * 1024L * 1024L, defaults.maxRepoBytes)
        assertFalse(defaults.allowLoopbackSourcePds)
        assertTrue(AccountBetaFeature.ATPROTO_ACCOUNT_MIGRATION in AccountBetaFeature.WELL_KNOWN)

        val prod =
            BlueskyMigrationConfig.fromEnvironment(
                readEnv = { key ->
                    when (key) {
                        BlueskyMigrationConfig.ENABLED_ENV_VAR -> "true"
                        BlueskyMigrationConfig.ALLOW_LOOPBACK_ENV_VAR -> "true"
                        BlueskyMigrationConfig.MAX_REPO_BYTES_ENV_VAR -> "1024"
                        else -> null
                    }
                },
                profile = RuntimeProfile.PRODUCTION,
            )
        assertTrue(prod.enabled)
        assertEquals(1024L, prod.maxRepoBytes)
        assertFalse(prod.allowLoopbackSourcePds)

        assertFailsWith<IllegalArgumentException> {
            BlueskyMigrationConfig.fromEnvironment(readEnv = { if (it == BlueskyMigrationConfig.MAX_REPO_BYTES_ENV_VAR) "0" else null })
        }
    }

    @Test
    fun `source pds url validator rejects ssrf targets and accepts public https origins`() {
        assertEquals("https://bsky.social", validateSourcePdsUrl("https://bsky.social/"))
        assertEquals("https://pds.alice.org", validateSourcePdsUrl("https://pds.alice.org"))
        assertEquals("http://127.0.0.1:2583", validateSourcePdsUrl("http://127.0.0.1:2583", allowLoopback = true))

        listOf(
            "http://bsky.social",
            "https://127.0.0.1",
            "http://localhost:8080",
            "https://[::1]",
            "https://169.254.169.254",
            "https://10.0.0.1",
            "https://192.168.1.1",
            "https://172.16.0.5",
            "https://internal.service.local",
            "https://user:pass@bsky.social",
            "https://bsky.social?foo=bar",
            "https://bsky.social/extra/path",
        ).forEach { bad ->
            assertFailsWith<MigrationValidationException>("Should reject $bad") {
                validateSourcePdsUrl(bad, allowLoopback = false)
            }
        }
    }

    @Test
    fun `routes enforce owner auth global flag and beta grant`() =
        testApplication {
            val hOff = BlueskyMigrationHarness(enabled = false)
            val user = hOff.createAccount("noflag", grantBeta = true)
            val token = hOff.tokenFor(user.id)
            configureMigrationApp(hOff)

            val noAuth = client.get("/api/v1/identity/migration/status")
            assertEquals(HttpStatusCode.Unauthorized, noAuth.status)

            val disabled =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"alice.bsky.social","identifier":"alice.bsky.social","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.NotImplemented, disabled.status)
            assertEquals("MIGRATION_UNAVAILABLE", migrationErrorCode(disabled.bodyAsText()))
        }

    @Test
    fun `routes reject non-beta account when global flag is enabled`() =
        testApplication {
            val h = BlueskyMigrationHarness(enabled = true)
            val user = h.createAccount("nobeta", grantBeta = false)
            val token = h.tokenFor(user.id)
            configureMigrationApp(h)

            val forbidden =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"alice.bsky.social","identifier":"alice.bsky.social","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.Forbidden, forbidden.status)
            assertEquals("MIGRATION_UNAVAILABLE", migrationErrorCode(forbidden.bodyAsText()))
        }
}
