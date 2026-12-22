package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.print.navigation.PostcardMailRoute
import app.logdate.feature.print.navigation.PrintOrdersRoute
import kotlinx.datetime.LocalDate

/** The ways other screens reach printing. */
internal class PrintNavigation(
    val openOrders: () -> Unit,
    private val mail: (PostcardMailRoute) -> Unit,
) {
    /** Starts a postcard from a photo, taken on [day]. */
    fun mailPhoto(
        uri: String,
        day: LocalDate?,
    ) = mail(PostcardMailRoute(uri, day))

    /** Starts a postcard whose front was already made in the canvas editor. */
    fun mailFinished(uri: String) = mail(PostcardMailRoute(uri, isFinished = true))
}

/** Null while [FeatureFlag.PRINTING] is off, so no screen offers a way in. */
@Composable
internal fun rememberPrintNavigation(
    flags: FeatureFlagStore,
    backStack: NavBackStack<NavKey>,
): PrintNavigation? {
    val isEnabled by remember(flags) { flags.observe(FeatureFlag.PRINTING) }
        .collectAsState(initial = FeatureFlag.PRINTING.defaultEnabled)
    return remember(isEnabled, backStack) {
        PrintNavigation(
            openOrders = { backStack.add(PrintOrdersRoute) },
            mail = { backStack.add(it) },
        ).takeIf { isEnabled }
    }
}
