@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.feature.postcards.navigation.PostcardsCollectionRoute
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.feature.postcards.ui.YearCarouselCard
import app.logdate.feature.postcards.ui.yearToLookBackOn
import app.logdate.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The ways other screens reach carousels and postcards. */
internal class CanvasNavigation(
    val open: (Uuid) -> Unit,
    /** Shows everything made so far. */
    val openAll: () -> Unit,
    private val make: (CanvasStart) -> Unit,
) {
    fun makeFromDay(day: LocalDate) = make(CanvasStart.Day(day))

    fun makeFromYear(year: Int) = make(CanvasStart.Year(year))

    fun makePostcard(photos: List<Uuid>) = make(CanvasStart.Photos(photos.map(Uuid::toString), CanvasFormat.POSTCARD))

    fun makeCarousel(photos: List<Uuid>) = make(CanvasStart.Photos(photos.map(Uuid::toString), CanvasFormat.CAROUSEL))
}

/** Null while [FeatureFlag.CANVAS_EDITOR] is off, so no screen offers a way in. */
@Composable
internal fun rememberCanvasNavigation(
    flags: FeatureFlagStore,
    backStack: NavBackStack<NavKey>,
): CanvasNavigation? {
    val isEnabled by remember(flags) { flags.observe(FeatureFlag.CANVAS_EDITOR) }
        .collectAsState(initial = FeatureFlag.CANVAS_EDITOR.defaultEnabled)
    return remember(isEnabled, backStack) {
        CanvasNavigation(
            open = { backStack.add(PostcardViewerRoute(it)) },
            openAll = { backStack.add(PostcardsCollectionRoute) },
            make = { backStack.add(PostcardEditorRoute(start = it)) },
        ).takeIf { isEnabled }
    }
}

/** The carousel of the year, offered in December and January. */
@Composable
internal fun YearCarousel(canvases: CanvasNavigation) {
    val year = remember { yearToLookBackOn(Clock.System.todayIn(TimeZone.currentSystemDefault())) } ?: return
    YearCarouselCard(
        year = year,
        onMake = { canvases.makeFromYear(year) },
        onOpen = canvases.open,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}
