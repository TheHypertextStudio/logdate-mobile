@file:Suppress("ktlint:standard:filename")

package app.logdate

import androidx.compose.ui.window.application
import app.logdate.client.sync.diagnostics.PrivateLocalAntilog
import app.logdate.desktop.startup.DesktopStartup
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier

/**
 * Launches the LogDate application.
 */
fun main() {
    val console = DebugAntilog()
    Napier.base(PrivateLocalAntilog { priority, message -> console.log(priority, "LogDate", null, message) })
    application { DesktopStartup() }
}
