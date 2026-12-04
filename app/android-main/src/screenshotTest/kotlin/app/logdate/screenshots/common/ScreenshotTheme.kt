@file:OptIn(ExperimentalResourceApi::class)

package app.logdate.screenshots.common

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.logdate.ui.common.formatting.LocalHourCycle
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.maps.LocalGoogleMapsAvailabilityOverride
import app.logdate.ui.theme.LogDateTheme
import app.logdate.util.HourCycle
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.LocalResourceReader

/**
 * Theme wrapper for screenshot tests that provides a custom [ResourceReader]
 * capable of loading Compose Multiplatform resources (.cvr files) from the
 * project's merged debug assets directory.
 *
 * Use this instead of [LogDateTheme] in all screenshot test composables to
 * ensure compose resources (strings, drawables) render correctly.
 */
@Composable
fun ScreenshotTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val resolvedDarkTheme = darkTheme ?: isSystemInDarkTheme()

    CompositionLocalProvider(
        LocalResourceReader provides ScreenshotResourceReader,
        // Pin "today" so relative dates are reproducible. Without this a scene showing a recent
        // date renders "Yesterday" when recorded and "May 4" the next day, and every reference
        // containing one rots on a timer with no code having changed.
        LocalToday provides SCREENSHOT_TODAY,
        // Pin the clock too, so a reference doesn't depend on the recording machine's 12/24-hour
        // setting. Previews choose the locale, which decides the rest of how a time reads.
        LocalHourCycle provides HourCycle.TwelveHour,
        // The renderer cannot draw a live Google Map, so a configured Maps key would leave map
        // areas blank. Screenshots always use the static map preview, with or without a key.
        LocalGoogleMapsAvailabilityOverride provides false,
    ) {
        LogDateTheme(darkTheme = resolvedDarkTheme) {
            content()
        }
    }
}

/**
 * The date every screenshot renders as if it were.
 *
 * Chosen to sit just after the fixtures' own dates so "Yesterday" and weekday names still appear
 * -- pinning it far in the future would make every scene fall back to an absolute date and stop
 * exercising the relative formatting at all.
 */
private val SCREENSHOT_TODAY = LocalDate(2026, 5, 5)
