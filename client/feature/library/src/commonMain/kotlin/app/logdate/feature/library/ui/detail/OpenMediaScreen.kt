@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.automirrored.filled.StopScreenShare
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.ImmersiveSystemBarEffect
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import app.logdate.ui.workspace.HalfFoldedLayout
import app.logdate.ui.workspace.WorkspacePanel
import kotlinx.coroutines.launch
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_back_to_library
import logdate.client.feature.library.generated.resources.cd_present
import logdate.client.feature.library.generated.resources.cd_print_postcard
import logdate.client.feature.library.generated.resources.cd_share_memory
import logdate.client.feature.library.generated.resources.cd_show_details
import logdate.client.feature.library.generated.resources.cd_stop_presenting
import logdate.client.feature.library.generated.resources.cd_view_full_screen
import logdate.client.feature.library.generated.resources.make_sticker
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * An open photo or video, with the person's words and its date laid over it.
 *
 * On its own page it fills the screen. On a half-folded device it takes one half and its details take
 * the other, so nothing sits on the fold. Beside the Library's grid it fills the panel it is given.
 *
 * Swiping sideways or the arrow keys move to the next one. A tap hides the words and the buttons to
 * show the picture alone. Swiping up opens the details, and swiping down goes back.
 *
 * @param besideGrid whether it sits in a panel beside the Library's grid.
 */
@Composable
internal fun OpenMediaScreen(
    details: OpenMediaDetails,
    actions: OpenMediaActions,
    items: List<MediaViewerItem>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    besideGrid: Boolean = false,
    problem: String? = null,
    presenter: OpenMediaPresenter = OpenMediaPresenter(),
) {
    val pager = rememberPagerState(initialPage = currentIndex.coerceIn(items.indices), pageCount = { items.size })
    FollowSelection(pager, items.size, currentIndex, onSelect)

    @Composable
    fun Pane(
        contained: Boolean,
        detailsElsewhere: Boolean,
    ) = OpenMediaPane(details, actions, items, currentIndex, pager, contained, detailsElsewhere, problem, presenter)

    Box(modifier.fillMaxSize().mediaKeys(pager, actions, presenter, takesFocus = !besideGrid)) {
        HalfFoldedLayout(
            focus = { Pane(contained = true, detailsElsewhere = true) },
            companion = { WorkspacePanel(Modifier.fillMaxSize()) { MediaDetails(details, actions, Modifier.fillMaxSize()) } },
            // Beside the grid it already has a half of its own.
            enabled = !besideGrid,
        ) { Pane(contained = besideGrid, detailsElsewhere = false) }
    }
}

/** Keeps the page on screen and the item the rest of the app knows as open the same, whichever moves first. */
@Composable
private fun FollowSelection(
    pager: PagerState,
    count: Int,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val latestIndex by rememberUpdatedState(currentIndex)
    val select by rememberUpdatedState(onSelect)
    LaunchedEffect(currentIndex, count) {
        if (currentIndex in 0 until count && pager.currentPage != currentIndex) pager.scrollToPage(currentIndex)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (it != latestIndex) select(it) } }
}

@Composable
private fun OpenMediaPane(
    details: OpenMediaDetails,
    actions: OpenMediaActions,
    items: List<MediaViewerItem>,
    currentIndex: Int,
    pager: PagerState,
    contained: Boolean,
    detailsElsewhere: Boolean,
    problem: String?,
    presenter: OpenMediaPresenter,
) {
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    // Keyed by item, because the page left behind and the next one are both on screen for a moment.
    var zoomedItem by remember { mutableStateOf<Uuid?>(null) }
    val zoomed = zoomedItem != null && items.getOrNull(pager.currentPage)?.uid == zoomedItem
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    val showsChrome = chromeVisible && !zoomed
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    PlatformBackHandler(enabled = detailsOpen) { detailsOpen = false }

    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().then(if (contained) Modifier else Modifier.windowInsetsPadding(sides))) {
                Presence(visible = presenter.state.isPresenting && presenter.state.mediaItems.size > 1) {
                    PresenterNavigationStrip(
                        items = presenter.state.mediaItems,
                        currentIndex = presenter.state.currentIndex,
                        onSelectItem = presenter.onPresentItem,
                        modifier = Modifier.padding(top = if (contained) Spacing.sm else TopControlsHeight),
                    )
                }
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag(OpenMediaTags.PAGER),
                    userScrollEnabled = items.size > 1 && !zoomed,
                ) { page ->
                    val item = items[page]
                    OpenMediaPage(
                        item = item,
                        // Only the open item's place is known; the others show theirs once they are open.
                        place = details.place.takeIf { page == currentIndex },
                        wordsVisible = showsChrome,
                        onOpenDay = actions.onOpenDay,
                        onOpenStickerSource = actions.onOpenStickerSource.takeIf { page == currentIndex },
                        onTap = { if (detailsOpen) detailsOpen = false else chromeVisible = !chromeVisible },
                        onZoomChange = { isZoomed ->
                            when {
                                isZoomed -> zoomedItem = item.uid
                                zoomedItem == item.uid -> zoomedItem = null
                            }
                        },
                        onSwipeUp = { if (!detailsElsewhere) detailsOpen = true },
                        onSwipeDown = { if (detailsOpen) detailsOpen = false else actions.onBack() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Presence(value = problem) { words -> MediaProblem(words) }
                Presence(visible = presenter.state.isPresenting) { PresentingControls(presenter, showsAudio = details.isVideo) }
            }
            Presence(visible = showsChrome, modifier = Modifier.align(Alignment.TopCenter), axis = PresenceAxis.Fade) {
                TopControls(
                    actions = actions,
                    presenter = presenter,
                    onShowDetails = { detailsOpen = true }.takeUnless { detailsElsewhere },
                    modifier =
                        if (contained) {
                            Modifier
                        } else {
                            Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                            )
                        },
                )
            }
            Presence(visible = detailsOpen && !detailsElsewhere, modifier = Modifier.align(Alignment.BottomCenter)) {
                MediaDetailsSheet(details, actions, onClose = { detailsOpen = false }, respectsInsets = !contained)
            }
        }
    }
    // The same dark ground everywhere, so a pale photo keeps its edges and nothing competes with it.
    PanelWhen(contained) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) { content() } }
}

/** Puts [content] in a panel when it is [contained] in part of the window. On its own page it reaches every edge. */
@Composable
internal fun PanelWhen(
    contained: Boolean,
    content: @Composable () -> Unit,
) {
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (contained) {
        WorkspacePanel(Modifier.fillMaxSize()) { content() }
    } else {
        ImmersiveSystemBarEffect()
        content()
    }
}

/** Back on one side, and what can be done with the open item on the other. */
@Composable
private fun TopControls(
    actions: OpenMediaActions,
    presenter: OpenMediaPresenter,
    onShowDetails: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(Spacing.sm),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MediaButton(PlatformIcons.back(), stringResource(Res.string.cd_back_to_library), actions.onBack)
        Spacer(Modifier.weight(1f))
        Presence(visible = presenter.state.isExternalDisplayAvailable, axis = PresenceAxis.Horizontal) {
            val presenting = presenter.state.isPresenting
            MediaButton(
                rememberVectorPainter(if (presenting) Icons.AutoMirrored.Filled.StopScreenShare else Icons.AutoMirrored.Filled.ScreenShare),
                stringResource(if (presenting) Res.string.cd_stop_presenting else Res.string.cd_present),
                if (presenting) presenter.onStop else presenter.onStart,
            )
        }
        Presence(value = actions.onShare, axis = PresenceAxis.Horizontal) {
            MediaButton(
                PlatformIcons.share(),
                stringResource(Res.string.cd_share_memory),
                it,
                Modifier.testTag(OpenMediaTags.SHARE),
            )
        }
        Presence(value = actions.onPrint, axis = PresenceAxis.Horizontal) {
            MediaButton(rememberVectorPainter(Icons.Outlined.Print), stringResource(Res.string.cd_print_postcard), it)
        }
        Presence(value = actions.onMakeSticker, axis = PresenceAxis.Horizontal) {
            MediaButton(
                rememberVectorPainter(Icons.Filled.ContentCut),
                stringResource(Res.string.make_sticker),
                it,
                Modifier.testTag(OpenMediaTags.MAKE_STICKER),
            )
        }
        Presence(value = onShowDetails, axis = PresenceAxis.Horizontal) {
            MediaButton(PlatformIcons.info(), stringResource(Res.string.cd_show_details), it)
        }
        Presence(value = actions.onFullScreen, axis = PresenceAxis.Horizontal) {
            MediaButton(rememberVectorPainter(Icons.Default.Fullscreen), stringResource(Res.string.cd_view_full_screen), it)
        }
    }
}

/** A button over a photo or video. Its shade keeps it readable over any picture. */
@Composable
private fun MediaButton(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconTooltip(label = label) {
        IconButton(
            onClick = onClick,
            modifier = modifier,
            colors =
                IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.mediaScrim,
                    contentColor = MaterialTheme.colorScheme.onMediaScrim,
                ),
        ) { Icon(icon, label) }
    }
}

/**
 * Moves between items with the arrow keys. Escape stops presenting, or else goes back.
 *
 * @param takesFocus whether the keys work as soon as this opens. Beside the grid they work once
 *   something in this panel is focused, so the grid keeps its own keys.
 */
@Composable
private fun Modifier.mediaKeys(
    pager: PagerState,
    actions: OpenMediaActions,
    presenter: OpenMediaPresenter,
    takesFocus: Boolean,
): Modifier {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
    val latestTakesFocus by rememberUpdatedState(takesFocus)
    LaunchedEffect(presenter.state.isPresenting) { if (latestTakesFocus) focus.requestFocus() }
    return focusRequester(focus)
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (event.key) {
                Key.DirectionRight, Key.DirectionLeft -> {
                    val page = pager.currentPage + if (event.key == forward) 1 else -1
                    if (page in 0 until pager.pageCount) scope.launch { pager.animateScrollToPage(page) }
                    true
                }

                Key.Escape -> {
                    if (presenter.state.isPresenting) presenter.onStop() else actions.onBack()
                    true
                }

                else -> {
                    false
                }
            }
        }.focusable(takesFocus)
}

internal object OpenMediaTags {
    const val PAGER = "open_media_pager"
    const val SHARE = "media_detail_share_action"
    const val MAKE_STICKER = "media_detail_make_sticker"
    const val WORDS = "open_media_words"
    const val DETAILS = "open_media_details"
}
