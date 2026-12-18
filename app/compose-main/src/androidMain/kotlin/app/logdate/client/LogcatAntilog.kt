package app.logdate.client

import android.util.Log
import app.logdate.client.sync.diagnostics.PrivateLocalAntilog
import io.github.aakira.napier.Antilog
import io.github.aakira.napier.LogLevel

/**
 * Writes Napier logs to logcat in every build, including minified ones.
 *
 * Napier's own [io.github.aakira.napier.DebugAntilog] derives its tag by walking the stack trace
 * at a fixed depth, which R8 inlining breaks - in a release build that index runs off the end and
 * the logging call itself throws. This deliberately does no stack introspection, so it is safe
 * under minification.
 *
 * Warnings and errors are kept in release builds because a release install that fails is
 * otherwise undiagnosable on-device: Crashlytics receives the breadcrumb, but nothing reaches
 * `adb logcat`. Lower levels stay debug-only so release logging stays quiet.
 *
 * Messages are redacted to fixed codes because they can carry journal content. On a debuggable build, a developer
 * can see the original message and stack trace on a test device by opting in with
 * `adb shell setprop log.tag.LogDateRaw VERBOSE`. The opt-in is per device and off by default, so a debug build on
 * a phone holding a real journal still logs only codes.
 */
class LogcatAntilog(
    private val isDebuggable: Boolean,
) : Antilog() {
    private val privateSink = PrivateLocalAntilog { priority, text -> writeSafeLog(priority, text) }

    override fun performLog(
        priority: LogLevel,
        tag: String?,
        throwable: Throwable?,
        message: String?,
    ) {
        privateSink.log(priority, tag, throwable, message)
        if (isDebuggable && Log.isLoggable(RAW_TAG, Log.VERBOSE)) {
            val trace = throwable?.let { "\n${Log.getStackTraceString(it)}" }.orEmpty()
            Log.println(priority.toLogPriority(), RAW_TAG, "${tag ?: DEFAULT_TAG}: ${message.orEmpty()}$trace")
        }
    }

    private fun LogLevel.toLogPriority(): Int =
        when (this) {
            LogLevel.VERBOSE -> Log.VERBOSE
            LogLevel.DEBUG -> Log.DEBUG
            LogLevel.INFO -> Log.INFO
            LogLevel.WARNING -> Log.WARN
            LogLevel.ERROR -> Log.ERROR
            LogLevel.ASSERT -> Log.ASSERT
        }

    private fun writeSafeLog(
        priority: LogLevel,
        text: String,
    ) {
        if (!isDebuggable && priority < LogLevel.WARNING) return
        when (priority) {
            LogLevel.VERBOSE -> Log.v(DEFAULT_TAG, text)
            LogLevel.DEBUG -> Log.d(DEFAULT_TAG, text)
            LogLevel.INFO -> Log.i(DEFAULT_TAG, text)
            LogLevel.WARNING -> Log.w(DEFAULT_TAG, text)
            LogLevel.ERROR -> Log.e(DEFAULT_TAG, text)
            LogLevel.ASSERT -> Log.wtf(DEFAULT_TAG, text)
        }
    }

    private companion object {
        const val DEFAULT_TAG = "LogDate"

        /** Tag for unredacted debug logs, enabled per device with `setprop log.tag.LogDateRaw VERBOSE`. */
        const val RAW_TAG = "LogDateRaw"
    }
}
