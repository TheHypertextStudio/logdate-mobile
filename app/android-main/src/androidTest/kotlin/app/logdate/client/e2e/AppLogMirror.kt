package app.logdate.client.e2e

import android.util.Log
import io.github.aakira.napier.Antilog
import io.github.aakira.napier.LogLevel
import io.github.aakira.napier.Napier
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Mirrors the app's own log lines to logcat under [TAG] while a test runs. The app's logcat
 * output is redacted, which leaves a failing recording journey with no account of what the editor
 * and recorder decided.
 */
internal class AppLogMirror : TestRule {
    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        object : Statement() {
            override fun evaluate() {
                val mirror =
                    object : Antilog() {
                        override fun performLog(
                            priority: LogLevel,
                            tag: String?,
                            throwable: Throwable?,
                            message: String?,
                        ) {
                            val stack = throwable?.stackTraceToString().orEmpty()
                            Log
                                .println(
                                    priority.ordinal + Log.VERBOSE,
                                    TAG,
                                    "${tag.orEmpty()} ${message.orEmpty()} $stack",
                                )
                        }
                    }
                Napier.base(mirror)
                try {
                    base.evaluate()
                } finally {
                    Napier.takeLogarithm(mirror)
                }
            }
        }

    companion object {
        const val TAG = "LogDateAppLog"
    }
}
