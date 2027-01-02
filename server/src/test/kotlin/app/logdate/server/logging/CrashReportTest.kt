package app.logdate.server.logging

import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.NotFoundException
import io.ktor.utils.io.ClosedByteChannelException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.nio.channels.ClosedChannelException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReportTest {
    @Test
    fun `the last cause names the crash`() {
        val root = failure("app.logdate.server.Notes", "read", "Notes.kt", 42, IllegalArgumentException())
        val report = report(RuntimeException(IllegalStateException(root)))

        assertEquals("java.lang.IllegalArgumentException", report.exception)
        assertEquals(listOf(CrashFrame("app.logdate.server.Notes.read", "Notes.kt", 42)), report.frames)
    }

    @Test
    fun `a cause without a stack leaves the exception that carried it`() {
        val bare = IllegalArgumentException().apply { stackTrace = emptyArray() }
        val carrier = failure("app.logdate.server.Notes", "read", "Notes.kt", 42, IllegalStateException(bare))

        assertEquals("java.lang.IllegalStateException", report(carrier).exception)
        assertNull(crashReport(bare, "1.2.3", null))
    }

    @Test
    fun `causes that loop still end`() {
        val first = IllegalStateException()
        val second = IllegalArgumentException(first)
        first.initCause(second)

        assertNotNull(crashReport(first, "1.2.3", null))
    }

    @Test
    fun `folders and values of another shape are left out`() {
        val frames =
            arrayOf(
                StackTraceElement("app.logdate.Notes", "read", "/Users/private-name/Notes.kt", 1),
                StackTraceElement("app.logdate.Notes", "write", "C:\\private-name\\Notes.kt", 2),
                StackTraceElement("app.logdate.Notes", "a name with spaces", "a file with spaces.kt", -2),
                StackTraceElement("app.logdate.Notes", "close", null, -1),
            )
        val report = report(IllegalStateException().apply { stackTrace = frames })

        assertEquals(
            listOf(
                CrashFrame("app.logdate.Notes.read", "Notes.kt", 1),
                CrashFrame("app.logdate.Notes.write", "Notes.kt", 2),
                CrashFrame("<unknown>"),
                CrashFrame("app.logdate.Notes.close"),
            ),
            report.frames,
        )
    }

    @Test
    fun `an exception whose class name does not fit is named by its parent`() {
        // The compiler names this class after the test, and the test's name has spaces.
        val unnamed = object : IllegalStateException() {}

        assertEquals("java.lang.IllegalStateException", report(unnamed).exception)
    }

    @Test
    fun `a deep stack keeps its first 60 frames`() {
        val deep = IllegalStateException()
        deep.stackTrace = Array(500) { StackTraceElement("app.logdate.Notes", "read$it", "Notes.kt", it) }

        val frames = report(deep).frames
        assertEquals(60, frames.size)
        assertEquals("app.logdate.Notes.read0", frames.first().symbol)
    }

    @Test
    fun `a report needs a version or a build of the right shape`() {
        val error = IllegalStateException()

        assertNull(crashReport(error, null, null))
        assertNull(crashReport(error, "", ""))
        assertNull(crashReport(error, "logdate-server@0123456789abcdef", "abc123"))
        assertEquals("77", crashReport(error, "1.2.3-beta", "77")?.build)
        assertNull(crashReport(error, "1.2.3-beta", "77")?.version)
        assertEquals("1.2.3", crashReport(error, "1.2.3", null)?.version)
    }

    @Test
    fun `only faults in the server count as crashes`() {
        assertTrue(isServerFault(IllegalStateException()))
        assertTrue(isServerFault(IOException()))
        assertTrue(isServerFault(ClosedByteChannelException(IllegalStateException())))

        assertFalse(isServerFault(CancellationException()))
        assertFalse(isServerFault(BadRequestException("")))
        assertFalse(isServerFault(NotFoundException()))
        assertFalse(isServerFault(ClosedChannelException()))
        assertFalse(isServerFault(ClosedByteChannelException(IOException())))
    }

    private fun report(error: Throwable) = assertNotNull(crashReport(error, "1.2.3", "77"))

    private fun failure(
        className: String,
        method: String,
        file: String,
        line: Int,
        error: Throwable,
    ) = error.apply { stackTrace = arrayOf(StackTraceElement(className, method, file, line)) }
}
