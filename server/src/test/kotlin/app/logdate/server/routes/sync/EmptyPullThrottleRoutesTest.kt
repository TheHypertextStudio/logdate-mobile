package app.logdate.server.routes.sync

import app.logdate.server.auth.JwtTokenService
import app.logdate.server.configureSyncTestApp
import app.logdate.server.ratelimit.RateLimitPolicy
import app.logdate.server.ratelimit.SlidingWindowRateLimiter
import app.logdate.server.sync.InMemoryLocationHistoryRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EmptyPullThrottleRoutesTest {
    private fun throttle() = EmptyPullThrottle(SlidingWindowRateLimiter(), RateLimitPolicy(maxRequests = 3, windowSeconds = 60))

    private suspend fun HttpClient.pull(
        path: String,
        auth: String,
        device: String? = PHONE,
    ): HttpResponse =
        get(path) {
            header(HttpHeaders.Authorization, auth)
            device?.let { header(DEVICE_ID_HEADER, it) }
        }

    @Test
    fun `each change feed refuses a device that keeps getting empty pages`() =
        testApplication {
            val env = configureSyncTestApp(emptyPullThrottle = throttle())
            val auth = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"

            for (feed in FEEDS) {
                repeat(3) { assertEquals(HttpStatusCode.OK, client.pull(feed, auth).status, "$feed empty page ${it + 1}") }
                val refused = client.pull(feed, auth)

                assertEquals(HttpStatusCode.TooManyRequests, refused.status, feed)
                assertTrue(assertNotNull(refused.headers[HttpHeaders.RetryAfter]).toLong() in 1..60, feed)
                assertTrue("RATE_LIMIT_EXCEEDED" in refused.bodyAsText(), feed)
            }
        }

    @Test
    fun `pages with changes never count`() =
        testApplication {
            val env = configureSyncTestApp(emptyPullThrottle = throttle())
            val auth = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"
            val upload =
                client.put("/api/v1/contents/note-1") {
                    header(HttpHeaders.Authorization, auth)
                    contentType(ContentType.Application.Json)
                    setBody(
                        """{"id":"note-1","type":"TEXT","content":"hello","mediaUri":null,"createdAt":1,"lastUpdated":1,"deviceId":"dev-1"}""",
                    )
                }
            assertEquals(HttpStatusCode.Created, upload.status, upload.bodyAsText())

            repeat(10) { assertEquals(HttpStatusCode.OK, client.pull("/api/v1/contents?since=0", auth).status) }
        }

    @Test
    fun `a page with changes on one feed clears the count on the others`() =
        testApplication {
            val env = configureSyncTestApp(emptyPullThrottle = throttle())
            val auth = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"
            repeat(3) { client.pull("/api/v1/journals?since=0", auth) }
            client.put("/api/v1/contents/note-1") {
                header(HttpHeaders.Authorization, auth)
                contentType(ContentType.Application.Json)
                setBody(
                    """{"id":"note-1","type":"TEXT","content":"hello","mediaUri":null,"createdAt":1,"lastUpdated":1,"deviceId":"dev-1"}""",
                )
            }

            assertEquals(HttpStatusCode.TooManyRequests, client.pull("/api/v1/journals?since=0", auth).status)
            assertEquals(HttpStatusCode.OK, client.pull("/api/v1/contents?since=0", auth).status)
            assertEquals(HttpStatusCode.OK, client.pull("/api/v1/journals?since=0", auth).status)
        }

    @Test
    fun `devices on one account have separate counts`() =
        testApplication {
            val env = configureSyncTestApp(emptyPullThrottle = throttle())
            val auth = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"
            repeat(3) { client.pull("/api/v1/journals?since=0", auth, device = PHONE) }

            assertEquals(HttpStatusCode.TooManyRequests, client.pull("/api/v1/journals?since=0", auth, device = PHONE).status)
            assertEquals(HttpStatusCode.OK, client.pull("/api/v1/journals?since=0", auth, device = TABLET).status)
        }

    @Test
    fun `requests without a device ID share one count per account`() =
        testApplication {
            val env = configureSyncTestApp(emptyPullThrottle = throttle())
            val auth = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"
            val otherAccount = "Bearer ${env.tokenService.generateAccessToken(UUID.randomUUID().toString())}"
            repeat(3) { client.pull("/api/v1/journals?since=0", auth, device = null) }

            assertEquals(HttpStatusCode.TooManyRequests, client.pull("/api/v1/journals?since=0", auth, device = "not-a-uuid").status)
            assertEquals(HttpStatusCode.OK, client.pull("/api/v1/journals?since=0", otherAccount, device = null).status)
        }

    @Test
    fun `the location history feed refuses a device that keeps getting empty pages`() =
        testApplication {
            val tokenService = JwtTokenService("test-secret-for-location-throttle")
            application {
                install(ContentNegotiation) { json() }
                routing {
                    route("/api/v1") { locationHistoryRoutes(tokenService, InMemoryLocationHistoryRepository(), emptyPulls = throttle()) }
                }
            }
            val auth = "Bearer ${tokenService.generateAccessToken(UUID.randomUUID().toString())}"

            repeat(3) { assertEquals(HttpStatusCode.OK, client.pull("/api/v1/location-history?since=0", auth).status) }
            assertEquals(HttpStatusCode.TooManyRequests, client.pull("/api/v1/location-history?since=0", auth).status)
        }

    private companion object {
        const val PHONE = "6f1c2a4e-6f4b-4d6e-9a43-1d2c3b4a5e6f"
        const val TABLET = "0b9c8d7e-1a2b-4c3d-8e9f-0a1b2c3d4e5f"
        val FEEDS =
            listOf(
                "/api/v1/contents?since=0",
                "/api/v1/journals?since=0",
                "/api/v1/associations?since=0",
                "/api/v1/drafts/changes?since=0",
                "/api/v1/moments?since=0",
            )
    }
}
