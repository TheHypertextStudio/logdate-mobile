@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.library.navigation.LibraryOverviewRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.stickers.maker.StickerModelPrefetcher
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import app.logdate.feature.stickers.segmentation.SegmentationCapabilities
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.ui.navigation.routeClass
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import kotlin.reflect.KClass
import kotlin.uuid.Uuid

/** Creation is offered only with the flag on and an engine that can create on this device. */
internal fun stickerCreationOffered(
    flagEnabled: Boolean,
    capabilities: SegmentationCapabilities,
): Boolean = flagEnabled && capabilities.canCreate

internal fun stickerMakerRouteFor(
    sourceUri: String,
    sourceNoteId: Uuid?,
): StickerMakerRoute = StickerMakerRoute(sourceUri = sourceUri, sourceNoteId = sourceNoteId?.toString())

/**
 * The `onMakeSticker` callback every photo surface takes, or null where stickers can't be made,
 * which hides the action. Feature modules never read the flag themselves.
 *
 * The flag is read first: while it is off, the segmentation engine is never resolved or read, so
 * Android's Play services check behind its capabilities does not run at startup.
 */
@Composable
internal fun rememberMakeStickerAction(onOpen: (StickerMakerRoute) -> Unit): ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? {
    val flags: FeatureFlagStore = koinInject()
    val flagEnabled by remember(flags) { flags.observe(FeatureFlag.STICKERS) }
        .collectAsState(initial = FeatureFlag.STICKERS.defaultEnabled)
    if (!flagEnabled) return null
    return rememberEngineMakeStickerAction(onOpen)
}

@Composable
private fun rememberEngineMakeStickerAction(onOpen: (StickerMakerRoute) -> Unit): ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? {
    val engine: StickerSegmentationEngine = koinInject()
    val capabilities by engine.capabilities.collectAsState()
    val currentOnOpen by rememberUpdatedState(onOpen)
    val action = remember { { sourceUri: String, sourceNoteId: Uuid? -> currentOnOpen(stickerMakerRouteFor(sourceUri, sourceNoteId)) } }
    return action.takeIf { stickerCreationOffered(flagEnabled = true, capabilities = capabilities) }
}

/**
 * Starts the subject finder's model download the first time a screen with a sticker action appears.
 * Nothing is resolved or downloaded while [enabled] is false.
 */
@Composable
internal fun StickerModelPrefetchEffect(enabled: Boolean) {
    val koin = getKoin()
    LaunchedEffect(koin, enabled) {
        if (enabled) koin.get<StickerModelPrefetcher>().prefetch()
    }
}

/** Routes whose screens carry Make a sticker. */
private val stickerEntryPointRoutes: Set<KClass<out NavKey>> =
    setOf(MediaDetailRoute::class, LibraryOverviewRoute::class, NoteDetailRoute::class, EntryEditorRoute::class)

/** Whether the screen for [route] carries Make a sticker, so composing it prefetches the model. */
internal fun hostsStickerEntryPoint(route: KClass<out NavKey>?): Boolean = route != null && route in stickerEntryPointRoutes

/** Prefetches the sticker model when a route with Make a sticker composes and creation is offered. */
@Composable
internal fun <T : Any> rememberStickerEntryPointDecorator(enabled: Boolean): NavEntryDecorator<T> {
    val currentEnabled by rememberUpdatedState(enabled)
    return remember {
        NavEntryDecorator { entry ->
            StickerModelPrefetchEffect(enabled = currentEnabled && hostsStickerEntryPoint(entry.routeClass()))
            entry.Content()
        }
    }
}
