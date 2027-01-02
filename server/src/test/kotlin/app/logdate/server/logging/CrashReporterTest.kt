package app.logdate.server.logging

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class CrashReporterTest {
    private val requests = Channel<HttpRequestData>(Channel.UNLIMITED)
    private val hub =
        HttpClient(
            MockEngine { request ->
                requests.send(request)
                respond("", HttpStatusCode.Accepted)
            },
        )
    private var sends = 0

    @Test
    fun `a failed request is reported without anything a person wrote`() =
        testApplication {
            val marker = "PRIVATE_JOURNAL_SENTINEL"
            val release = mapOf("STUDIO_VERSION" to "1.2.3", "STUDIO_BUILD" to "77")
            application {
                install(Koin) { modules(module { single { hub } }) }
                installRequestDiagnostics(onCrash = installCrashReporter(release::get)::report)
                routing {
                    get("/notes/{id}") {
                        val cause = IllegalArgumentException("$marker\n\tat $marker.$marker($marker.kt:1)")
                        throw IllegalStateException(marker, cause)
                    }
                }
            }
            val response = client.get("/notes/$marker?text=$marker") { header("Authorization", marker) }

            assertEquals(HttpStatusCode.InternalServerError, response.status)
            val request = requests.receive()
            assertEquals(CRASH_HUB, request.url.toString())
            assertEquals(HttpMethod.Post, request.method)
            assertEquals(ContentType.Application.Json, request.body.contentType)
            assertFalse(request.headers.toString().contains(marker))
            val body = request.body.toByteArray().decodeToString()
            assertFalse(body.contains(marker))

            val report = Json.parseToJsonElement(body).jsonObject
            val frames = report.getValue("frames").jsonArray
            assertEquals(
                buildJsonObject {
                    put("schema", 1)
                    put("component", "logdate-mobile.server")
                    put("source", "server")
                    put("kind", "crash")
                    put("version", "1.2.3")
                    put("build", "77")
                    put("exception", "java.lang.IllegalArgumentException")
                    put("frames", frames)
                },
                report,
            )
            assertEquals(JsonPrimitive("CrashReporterTest.kt"), frames.first().jsonObject["file"])
        }

    @Test
    fun `a request the client got wrong is not a crash`() =
        testApplication {
            val reporter = reporter()
            application {
                installRequestDiagnostics(onCrash = reporter::report)
                routing { get("/notes") { throw BadRequestException("") } }
            }

            assertEquals(HttpStatusCode.BadRequest, client.get("/notes").status)
            assertEquals(0, sends)
        }

    @Test
    fun `a hub that never answers does not hold the response`() =
        testApplication {
            val asked = CompletableDeferred<Unit>()
            val silent =
                HttpClient(
                    MockEngine {
                        asked.complete(Unit)
                        awaitCancellation()
                    },
                )
            val reporter = CrashReporter("1.2.3", "77", CoroutineScope(Dispatchers.IO)) { silent }
            application {
                installRequestDiagnostics(onCrash = reporter::report)
                routing { get("/notes") { throw IllegalStateException() } }
            }

            assertEquals(HttpStatusCode.InternalServerError, client.get("/notes").status)
            asked.await()
        }

    @Test
    fun `a hub that never answers is given up on after 5 seconds`() =
        runTest {
            val cancelledAt = CompletableDeferred<Long>()
            val silent =
                HttpClient(
                    MockEngine.create {
                        dispatcher = UnconfinedTestDispatcher(testScheduler)
                        addHandler {
                            try {
                                awaitCancellation()
                            } finally {
                                cancelledAt.complete(currentTime)
                            }
                        }
                    },
                )
            CrashReporter("1.2.3", "77", this) { silent }.report(IllegalStateException())

            assertEquals(5.seconds.inWholeMilliseconds, cancelledAt.await())
        }

    @Test
    fun `the same crash is sent once a minute and all crashes at most 5 times`() {
        val time = TestTimeSource()
        val reporter = reporter(time)

        repeat(3) { reporter.report(crashIn("first")) }
        assertEquals(1, sends)

        repeat(10) { reporter.report(crashIn("other$it")) }
        assertEquals(5, sends)

        time += 59.seconds
        reporter.report(crashIn("first"))
        assertEquals(5, sends)

        time += 1.seconds
        reporter.report(crashIn("first"))
        assertEquals(6, sends)
    }

    @Test
    fun `nothing is sent when the release is unknown`() {
        reporter(version = null, build = null).report(IllegalStateException())

        assertEquals(0, sends)
    }

    @Test
    fun `reporting never throws`() {
        val broken = CrashReporter("1.2.3", "77", CoroutineScope(Dispatchers.Unconfined)) { error("No client") }

        broken.report(IllegalStateException())
    }

    /** Starts each send before `report` returns, so a test can count them without waiting. */
    private fun reporter(
        time: TestTimeSource = TestTimeSource(),
        version: String? = "1.2.3",
        build: String? = "77",
    ) = CrashReporter(version, build, CoroutineScope(Dispatchers.Unconfined), time) {
        sends++
        hub
    }

    private fun crashIn(method: String) =
        IllegalStateException().apply {
            stackTrace = arrayOf(StackTraceElement("app.logdate.server.Notes", method, "Notes.kt", 1))
        }
}
