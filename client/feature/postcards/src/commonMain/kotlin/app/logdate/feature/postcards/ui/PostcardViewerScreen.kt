@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_delete_detail
import logdate.client.feature.postcards.generated.resources.postcards_delete_title
import logdate.client.feature.postcards.generated.resources.postcards_viewer_load_error
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_delete
import logdate.client.ui.generated.resources.common_edit
import logdate.client.ui.generated.resources.common_preview
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * A finished postcard or carousel, filling the screen. Tapping a photo opens the day it was taken.
 *
 * @param onOpenDay opens a day, or null where there is no such screen
 */
@Composable
fun PostcardViewerScreen(
    postcardId: Uuid,
    viewModel: PostcardViewerViewModel =
        koinViewModel(
            key = "PostcardViewer-$postcardId",
            parameters = { parametersOf(postcardId) },
        ),
    onNavigateBack: () -> Unit = {},
    onEditPostcard: (Uuid) -> Unit = {},
    onOpenDay: ((LocalDate) -> Unit)? = null,
    onPrint: ((String) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsState()
    var mode by rememberSaveable { mutableStateOf(ViewerMode.VIEW) }
    var slide by rememberSaveable { mutableIntStateOf(0) }
    var isConfirmingDelete by rememberSaveable { mutableStateOf(false) }
    val isDeleted by viewModel.isDeleted.collectAsState()
    val loaded = uiState as? PostcardViewerUiState.Loaded
    LaunchedEffect(isDeleted) { if (isDeleted) onNavigateBack() }
    if (isConfirmingDelete) {
        DeleteCanvasDialog(
            onDelete = {
                isConfirmingDelete = false
                viewModel.delete()
            },
            onDismiss = { isConfirmingDelete = false },
        )
    }

    val held = rememberLastLoaded(loaded)
    val painter = rememberCanvasPainter()
    val images = rememberCanvasImages(held?.document, held?.stickerUriMap.orEmpty())
    val slides = remember { SlidesPosition() }
    val screen = ViewerScreen(held, if (held == null) ViewerMode.VIEW else mode)

    ScreensAroundSlides(screen, isDark = screen.mode == ViewerMode.PREVIEW, contentKey = { it.mode }) { (canvas, shown) ->
        when {
            canvas != null && shown == ViewerMode.SHARE -> {
                CanvasShareScreen(
                    document = canvas.document,
                    stickerUris = canvas.stickerUriMap,
                    painter = painter,
                    images = images,
                    slide = slide,
                    onSlide = { slide = it },
                    slides = slides,
                    onBack = { mode = ViewerMode.VIEW },
                    onCaption = viewModel::setCaption,
                    onPrint = onPrint,
                )
            }

            canvas != null && shown == ViewerMode.PREVIEW -> {
                CanvasPreview(
                    document = canvas.document,
                    slide = slide,
                    painter = painter,
                    images = images,
                    onSlide = { slide = it },
                    onClose = { mode = ViewerMode.VIEW },
                    slides = slides,
                )
            }

            else -> {
                val bar =
                    ViewerBar(
                        title = loaded?.document?.title.orEmpty(),
                        onBack = onNavigateBack,
                        actions =
                            viewerActions(
                                document = loaded?.document,
                                onPreview = { mode = ViewerMode.PREVIEW },
                                onEdit = { onEditPostcard(postcardId) },
                                onShare = { mode = ViewerMode.SHARE },
                                onDelete = { isConfirmingDelete = true },
                            ),
                    )
                ContentSwap(uiState is PostcardViewerUiState.Unavailable, Modifier.fillMaxSize()) { isUnavailable ->
                    if (isUnavailable) {
                        UnavailableCanvas(onNavigateBack)
                    } else {
                        PostcardViewerContent(
                            document = loaded?.document,
                            images = images,
                            painter = painter,
                            slide = slide,
                            onSlide = { slide = it },
                            onPhotoTap = onOpenDay?.let { open -> { photo -> photo.takenAt?.let { open(it.dayTaken()) } } },
                            bar = bar,
                            slides = slides,
                        )
                    }
                }
            }
        }
    }
}

/** What the viewer shows, and of which canvas. */
private data class ViewerScreen(
    val canvas: PostcardViewerUiState.Loaded?,
    val mode: ViewerMode,
)

/** What was loaded, kept for a screen that is still leaving after it was deleted. */
@Composable
private fun rememberLastLoaded(loaded: PostcardViewerUiState.Loaded?): PostcardViewerUiState.Loaded? {
    val last = remember { mutableStateOf(loaded) }
    if (loaded != null) last.value = loaded
    return last.value
}

/** Says that a canvas can't be shown, with a way back. */
@Composable
private fun UnavailableCanvas(onBack: () -> Unit) =
    ViewerFrame(ViewerBar(onBack = onBack), rememberCanvasViewportState(), canvasHeight = { it }) { viewport ->
        Box(Modifier.betweenControls(viewport), contentAlignment = Alignment.Center) {
            CanvasMessage(stringResource(Res.string.postcards_viewer_load_error), stringResource(UiRes.string.common_back), onBack)
        }
    }

@Composable
internal fun viewerActions(
    document: PostcardDocument?,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
): List<EditorAction> {
    val canShow = document?.isBlank == false
    return listOf(
        EditorAction(Icons.Outlined.Visibility, stringResource(UiRes.string.common_preview), isEnabled = canShow, onClick = onPreview),
        EditorAction(Icons.Outlined.Edit, stringResource(UiRes.string.common_edit), isEnabled = document != null, onClick = onEdit),
        EditorAction(Icons.Outlined.Share, stringResource(UiRes.string.common_share), isEnabled = canShow, onClick = onShare),
        EditorAction(Icons.Outlined.Delete, stringResource(UiRes.string.common_delete), isEnabled = document != null, onClick = onDelete),
    )
}

/** What a finished canvas is open for. */
private enum class ViewerMode {
    VIEW,
    PREVIEW,
    SHARE,
}

@Composable
private fun DeleteCanvasDialog(
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.postcards_delete_title)) },
        text = { Text(stringResource(Res.string.postcards_delete_detail)) },
        confirmButton = { TextButton(onClick = onDelete) { Text(stringResource(UiRes.string.common_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiRes.string.common_cancel)) } },
    )
}

/** The name of a finished canvas and what can be done with it. */
class ViewerBar internal constructor(
    val title: String = "",
    val onBack: () -> Unit = {},
    internal val actions: List<EditorAction> = emptyList(),
)

/** The canvas to look at: slides to swipe through, and pinching to look closer. While it loads, a blank slide stands in for it. */
@Composable
internal fun PostcardViewerContent(
    document: PostcardDocument?,
    images: CanvasImages,
    painter: CanvasPainter,
    slide: Int,
    onSlide: (Int) -> Unit,
    onPhotoTap: ((CanvasElement.Photo) -> Unit)? = null,
    bar: ViewerBar = ViewerBar(),
    slides: SlidesPosition = remember { SlidesPosition() },
) {
    val content = remember(document, painter) { document?.let(painter::contentArea) }
    val scene = remember(document, painter) { document?.let { CanvasScene.of(it, painter) } }
    ViewerFrame(
        bar = bar,
        viewport = rememberCanvasViewportState(slides),
        canvasHeight = { document?.heightAcross(it, content) ?: (it / PLACEHOLDER_SHAPE) },
        strip = { viewport ->
            Presence(value = scene?.takeIf { document?.frame?.format == CanvasFormat.CAROUSEL }, axis = PresenceAxis.None) { shown ->
                SlideStrip(
                    scene = shown,
                    count = shown.slides.size,
                    slide = slide,
                    painter = painter,
                    images = images,
                    onSlide = {
                        viewport.isZoomed = false
                        onSlide(it)
                    },
                    onAddSlide = null,
                )
            }
        },
    ) { viewport ->
        ContentSwap(document, Modifier.fillMaxSize(), contentKey = { it == null }) { shown ->
            if (shown == null || scene == null) {
                SlidePlaceholder(viewport)
            } else {
                CanvasSurface(
                    document = shown,
                    slide = slide,
                    painter = painter,
                    images = images,
                    viewport = viewport,
                    onSlideChange = onSlide,
                    scene = scene,
                    onElementTap = onPhotoTap?.let { open -> { element -> if (element is CanvasElement.Photo) open(element) } },
                )
            }
        }
    }
}

/** A blank slide where the canvas will be. */
@Composable
private fun SlidePlaceholder(viewport: CanvasViewportState) =
    Box(Modifier.betweenControls(viewport).padding(Spacing.lg), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(PLACEHOLDER_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .loadingDescription(),
        )
    }

/**
 * A finished canvas under its [bar]. A short window has no height for a bar across it, so the way back and the
 * actions stand at the sides. A folded device has a half to spare for the actions, where they lie within reach.
 */
@Composable
private fun ViewerFrame(
    bar: ViewerBar,
    viewport: CanvasViewportState,
    canvasHeight: (Dp) -> Dp,
    strip: @Composable (CanvasViewportState) -> Unit = {},
    canvas: @Composable (CanvasViewportState) -> Unit,
) {
    val slidesUnder: @Composable () -> Unit = { strip(viewport) }

    @Composable
    fun Stage(
        controls: FloatingControls,
        insets: WindowInsets,
    ) = FloatingLayout(canvasHeight, { canvas(viewport) }, controls, viewport.covered, Modifier.fillMaxSize(), insets)

    FoldedHalves(
        canvas = { isWiderThanTall, insets ->
            val controls =
                if (isWiderThanTall) {
                    FloatingControls(start = { FloatingBackButton(bar.onBack) })
                } else {
                    FloatingControls(top = { ViewerTopBar(bar, emptyList()) })
                }
            Stage(controls, insets)
        },
        controls = {
            val controls = FloatingControls(strip = slidesUnder, bottom = { ViewerToolbar(bar) })
            FloatingLayout(null, {}, controls, remember { CoveredCanvas() }, Modifier.fillMaxSize(), it)
        },
    ) { insets ->
        val controls =
            if (maxWidth > maxHeight && maxHeight < TallHeight) {
                FloatingControls(
                    start = { FloatingBackButton(bar.onBack) },
                    end = { ViewerToolbar(bar, Modifier.fillMaxHeight(), isVertical = true) },
                )
            } else {
                FloatingControls(top = { ViewerTopBar(bar, bar.actions) }, strip = slidesUnder)
            }
        Stage(controls, insets)
    }
}

@Composable
private fun ViewerToolbar(
    bar: ViewerBar,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) = Presence(visible = bar.actions.isNotEmpty(), axis = PresenceAxis.None) {
    EditorToolbar(bar.actions, SurfaceChange(if (isVertical) SurfaceEdge.END else SurfaceEdge.BOTTOM, isMain = true), modifier, isVertical)
}

@Composable
private fun ViewerTopBar(
    bar: ViewerBar,
    actions: List<EditorAction>,
) {
    TopAppBar(
        title = {
            ContentSwap(bar.title) {
                Text(
                    it,
                    modifier = Modifier.headingText(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = bar.onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(UiRes.string.common_back))
            }
        },
        actions = {
            actions.forEach { action ->
                IconTooltip(action.label) {
                    IconButton(
                        onClick = action.onClick,
                        enabled = action.isEnabled,
                    ) { Icon(action.icon, contentDescription = action.label) }
                }
            }
        },
        windowInsets = WindowInsets(0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0f)),
    )
}

/** Width divided by height of the most common slide. */
private const val PLACEHOLDER_SHAPE = 0.8f
