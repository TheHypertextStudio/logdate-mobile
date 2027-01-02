package app.logdate.server.logging

import io.ktor.server.engine.defaultExceptionStatusCode
import io.ktor.util.cio.ChannelIOException
import io.ktor.utils.io.ClosedByteChannelException
import kotlinx.serialization.Serializable
import java.io.IOException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.CancellationException

private const val MAX_CAUSES = 8
private const val MAX_FRAMES = 60
private const val MAX_LINE = 10_000_000
private val CLIENT_ERRORS = 400..499
private val CLASS_NAME = Regex("""[A-Za-z_$][\w$.]{0,159}""")
private val SYMBOL = Regex("""[\w$.<>\-:~\[\]()*&@/#,=+]{1,300}""")
private val FILE_NAME = Regex("""[\w.+\-$\[\]()@]{1,120}""")
private val VERSION = Regex("""\d{1,5}(\.\d{1,5}){0,3}""")
private val BUILD = Regex("""\d{1,12}""")

/**
 * One crash in the only shape the Studio's crash hub accepts. The hub rejects any other field or
 * value, so this changes only together with the contract in product-standards,
 * `docs/production-health.md`.
 */
@Serializable
internal data class CrashReport(
    val schema: Int,
    val component: String,
    val source: String,
    val kind: String,
    val version: String? = null,
    val build: String? = null,
    val exception: String,
    val frames: List<CrashFrame>,
)

@Serializable
internal data class CrashFrame(
    val symbol: String,
    val file: String? = null,
    val line: Int? = null,
)

/**
 * The report for [error], or null when the release is unknown or no stack says where it happened.
 *
 * It reads only class names and stack frames. An exception's message is never read, because it often
 * quotes the value that failed, and that value can be something a person wrote.
 */
internal fun crashReport(
    error: Throwable,
    version: String?,
    build: String?,
): CrashReport? {
    val knownVersion = version?.takeIf(VERSION::matches)
    val knownBuild = build?.takeIf(BUILD::matches)
    if (knownVersion == null && knownBuild == null) return null
    // The last cause went wrong; the exceptions around it only carried it. Some causes have no stack.
    val root = error.causes().lastOrNull { it.stackTrace.isNotEmpty() } ?: return null
    return CrashReport(
        schema = 1,
        component = "logdate-mobile.server",
        source = "server",
        kind = "crash",
        version = knownVersion,
        build = knownBuild,
        exception = generateSequence<Class<*>>(root.javaClass) { it.superclass }.map { it.name }.first(CLASS_NAME::matches),
        frames = root.stackTrace.take(MAX_FRAMES).map(::crashFrame),
    )
}

private fun crashFrame(element: StackTraceElement): CrashFrame {
    // Only the file's name is kept, because a folder can hold a person's name.
    val file = element.fileName?.substringAfterLast('/')?.substringAfterLast('\\')
    return CrashFrame(
        symbol = "${element.className}.${element.methodName}".takeIf(SYMBOL::matches) ?: "<unknown>",
        file = file?.takeIf { '.' in it && FILE_NAME.matches(it) },
        line = element.lineNumber.takeIf { it in 0..MAX_LINE },
    )
}

/**
 * Whether a failed request points at a fault in the server. A cancelled request, a request the
 * client got wrong and a client that hung up do not.
 */
internal fun isServerFault(error: Throwable): Boolean {
    if (error is CancellationException) return false
    if (defaultExceptionStatusCode(error)?.value in CLIENT_ERRORS) return false
    val causes = error.causes()
    val hungUp = causes.any { it is ClosedByteChannelException || it is ChannelIOException || it is ClosedChannelException }
    return !(hungUp && causes.last() is IOException)
}

/** The exception and what caused it, outermost first. The limit ends a chain that loops. */
private fun Throwable.causes(): List<Throwable> = generateSequence(this) { it.cause }.take(MAX_CAUSES).toList()
