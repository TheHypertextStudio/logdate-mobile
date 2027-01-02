package app.logdate.server.logging

import io.ktor.client.HttpClient
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.koin.ktor.ext.inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal const val CRASH_HUB = "https://product-admin-hooks.hypertext.studio/crashes"
private const val REPORTS_PER_MINUTE = 5
private val SEND_TIMEOUT = 5.seconds

/**
 * Tells the Studio's crash hub about failures the server did not expect.
 *
 * Each running instance sends the same crash at most once a minute and at most five reports a
 * minute, so the hub's counts are a lower bound.
 */
internal class CrashReporter(
    private val version: String?,
    private val build: String?,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val client: () -> HttpClient,
) {
    private val sent = mutableMapOf<String, TimeMark>()

    /** Returns at once and never throws, because reporting a crash must not cause another. */
    fun report(error: Throwable) {
        runCatching {
            val report = crashReport(error, version, build) ?: return
            if (isDue(report)) scope.launch { runCatching { send(report) } }
        }
    }

    private fun isDue(report: CrashReport): Boolean =
        synchronized(sent) {
            sent.values.removeIf { it.elapsedNow() >= 1.minutes }
            val first = report.frames.first()
            val crash = "${report.exception} ${first.symbol} ${first.file}"
            if (crash in sent || sent.size >= REPORTS_PER_MINUTE) return false
            sent[crash] = timeSource.markNow()
            true
        }

    private suspend fun send(report: CrashReport) =
        withTimeout(SEND_TIMEOUT) {
            client()
                .preparePost(CRASH_HUB) {
                    setBody(TextContent(Json.encodeToString(report), ContentType.Application.Json))
                }.execute { }
        }
}

/**
 * Creates the server's [CrashReporter] and stops it with the application. With neither
 * `STUDIO_VERSION` nor `STUDIO_BUILD` set, it sends nothing.
 */
internal fun Application.installCrashReporter(readEnv: (String) -> String? = System::getenv): CrashReporter {
    val client by inject<HttpClient>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    monitor.subscribe(ApplicationStopped) { scope.cancel() }
    return CrashReporter(
        version = readEnv("STUDIO_VERSION")?.trim(),
        build = readEnv("STUDIO_BUILD")?.trim(),
        scope = scope,
    ) { client }
}
