@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.navigation

import androidx.compose.runtime.Composable
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.feature.core.settings.ui.FeatureSwitches
import app.logdate.feature.core.settings.ui.rememberFeatureEnabled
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
    when (rememberFeatureEnabled(flag, featureSwitches)) {
        null -> Unit
        false -> ExitDeferredRoute(onExit)
        true -> content()
    }
}
