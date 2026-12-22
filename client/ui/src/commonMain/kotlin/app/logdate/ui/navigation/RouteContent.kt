@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.Spacing
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_go_back
import logdate.client.ui.generated.resources.common_try_again
import logdate.client.ui.generated.resources.route_error_title
import logdate.client.ui.generated.resources.route_not_found_title
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What a navigation route has to draw: every state has something on screen, so a route is never blank. */
sealed interface RouteLoad<out T> {
    /** The route's data is on its way. */
    data object Loading : RouteLoad<Nothing>

    /** The route's data is ready to draw. */
    data class Ready<T>(
        val value: T,
    ) : RouteLoad<T>

    /** What the route points at does not exist, for example a deleted journal or a redirect cycle. */
    data object NotFound : RouteLoad<Nothing>

    /** Loading failed or took longer than the route allows. */
    data object Failed : RouteLoad<Nothing>
}

/** How long a route may show its loading state before it offers a retry instead. */
val RouteLoadingTimeout: Duration = 10.seconds

/**
 * Draws a route from its first frame: a loading indicator, the content, a not-found message, or an error with
 * retry. Use it in every navigation entry whose content waits on data instead of returning early, which leaves
 * the screen blank. Loading that lasts longer than [loadingTimeout] turns into the error state and logs [route]
 * so a stuck flow shows up in logcat with the screen it blanked.
 */
@Composable
fun <T> RouteContent(
    load: RouteLoad<T>,
    route: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    loadingTimeout: Duration = RouteLoadingTimeout,
    content: @Composable (T) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var timedOut by remember { mutableStateOf(false) }
    val waiting = load is RouteLoad.Loading
    LaunchedEffect(waiting, attempt) {
        timedOut = false
        if (!waiting) return@LaunchedEffect
        delay(loadingTimeout)
        Napier.e { "Route $route is still loading after $loadingTimeout" }
        timedOut = true
    }
    val shown = if (waiting && timedOut) RouteLoad.Failed else load
    ContentSwap(
        targetState = shown,
        modifier = modifier,
        contentKey = { it::class },
        label = "RouteContent",
    ) { state ->
        when (state) {
            RouteLoad.Loading -> {
                RouteLoading()
            }

            is RouteLoad.Ready -> {
                content(state.value)
            }

            RouteLoad.NotFound -> {
                RouteMessage(title = stringResource(Res.string.route_not_found_title)) { RouteBack(onBack) }
            }

            RouteLoad.Failed -> {
                RouteMessage(title = stringResource(Res.string.route_error_title)) {
                    FilledTonalButton(onClick = {
                        attempt++
                        onRetry()
                    }) { Text(stringResource(Res.string.common_try_again)) }
                    RouteBack(onBack)
                }
            }
        }
    }
}

@Composable
private fun RouteLoading() {
    Column(
        modifier = Modifier.fillMaxSize().testTag(ROUTE_LOADING_TAG),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoadingIndicator(Modifier.loadingDescription())
    }
}

@Composable
private fun RouteMessage(
    title: String,
    actions: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.lg).testTag(ROUTE_MESSAGE_TAG),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = Spacing.sm).headingText(),
        )
        actions()
    }
}

@Composable
private fun RouteBack(onBack: () -> Unit) {
    TextButton(onClick = onBack) { Text(stringResource(Res.string.common_go_back)) }
}

/** Test tag on a route's loading state. */
const val ROUTE_LOADING_TAG = "route_loading"

/** Test tag on a route's not-found or error state. */
const val ROUTE_MESSAGE_TAG = "route_message"
