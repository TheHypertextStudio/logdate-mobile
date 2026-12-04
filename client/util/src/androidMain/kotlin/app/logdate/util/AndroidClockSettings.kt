package app.logdate.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.startup.Initializer

/**
 * Holds the application context that reading the "Use 24-hour format" system setting needs, and
 * refreshes [SystemClockFormat] when that setting, the time zone, or the locale changes.
 */
internal object AndroidClockSettings {
    @Volatile
    var context: Context? = null
        private set

    private val changes =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                SystemClockFormat.refresh()
            }
        }

    fun install(context: Context) {
        val applicationContext = context.applicationContext ?: context
        if (this.context != null) return
        this.context = applicationContext
        val filter =
            IntentFilter().apply {
                // Android sends TIME_SET when the person switches between 12- and 24-hour time.
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applicationContext.registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            applicationContext.registerReceiver(changes, filter)
        }
        SystemClockFormat.refresh()
    }
}

/**
 * Installs [AndroidClockSettings] at process start, before any screen formats a time.
 */
class ClockSettingsInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        AndroidClockSettings.install(context)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
