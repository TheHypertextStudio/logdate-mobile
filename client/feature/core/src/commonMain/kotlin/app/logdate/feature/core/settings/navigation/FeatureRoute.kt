@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.navigation

import androidx.compose.runtime.Composable
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.feature.core.settings.ui.FeatureSwitches
import app.logdate.feature.core.settings.ui.rememberFeatureEnabled
import app.logdate.ui.motion.ContentSwap
import org.koin.compose.koinInject

/**
 * Shows a page only while [flag] is turned on for this installation.
 *
 * Until the stored value has been read for the first time the route renders nothing, so someone
 * who has the feature on is not sent back while it loads. While the feature is off the route closes
 * through [onExit], the way a deferred route does, and [content] is never composed, so its view
 * model does not start. Turning the feature off closes the pages and leaves what they stored as it is.
 */
@Composable
fun FeatureRoute(
    flag: FeatureFlag,
    onExit: () -> Unit,
    featureSwitches: FeatureSwitches = koinInject(),
    content: @Composable () -> Unit,
) {
    ContentSwap(targetState = rememberFeatureEnabled(flag, featureSwitches)) { enabled ->
        when (enabled) {
            null -> Unit
            false -> ExitDeferredRoute(onExit)
            true -> content()
        }
    }
}

/**
 * Shows a page while this release offers [flag], whether or not the feature is turned on.
 *
 * For a feature whose page holds its own switch, such as Events: turning the feature off on that
 * page leaves the page open, so it can be turned back on. While the feature is not offered the
 * route closes through [onExit] and [content] is never composed.
 *
 * @param available whether the feature is offered; defaults to [FeatureFlag.isAvailable]
 */
@Composable
fun AvailableFeatureRoute(
    flag: FeatureFlag,
    onExit: () -> Unit,
    available: Boolean = flag.isAvailable,
    content: @Composable () -> Unit,
) {
    ContentSwap(targetState = available) { offered ->
        if (offered) content() else ExitDeferredRoute(onExit)
    }
}
