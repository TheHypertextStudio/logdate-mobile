@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.common.AlertDialog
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

    ContentSwap(loaded?.let { it to mode }, contentKey = { it?.second ?: ViewerMode.VIEW }) { opened ->
        if (opened?.second == ViewerMode.SHARE) {
            val (document, stickerUriMap) = opened.first
            CanvasShareScreen(document, stickerUriMap, rememberCanvasPainter(), onBack = { mode = ViewerMode.VIEW }, onPrint = onPrint)
        } else if (opened?.second == ViewerMode.PREVIEW) {
            val (document, stickerUriMap) = opened.first
            CanvasPreview(
                document = document,
                slide = slide,
                painter = rememberCanvasPainter(),
                images = rememberCanvasImages(document, stickerUriMap),
                onSlide = { slide = it },
                onClose = { mode = ViewerMode.VIEW },
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                loaded?.document?.title.orEmpty(),
                                modifier = Modifier.headingText(),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onNavigateBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(UiRes.string.common_back))
                            }
                        },
                        actions = {
                            Presence(value = loaded, axis = PresenceAxis.Horizontal) { shown ->
                                Row {
                                    PreviewButton(shown.document.elements.isNotEmpty(), onClick = { mode = ViewerMode.PREVIEW })
                                    IconButton(onClick = { onEditPostcard(shown.document.id) }) {
                                        Icon(Icons.Filled.Edit, contentDescription = stringResource(UiRes.string.common_edit))
                                    }
                                    IconButton(onClick = { mode = ViewerMode.SHARE }, enabled = shown.document.elements.isNotEmpty()) {
                                        Icon(Icons.Filled.Share, contentDescription = stringResource(UiRes.string.common_share))
                                    }
                                    IconButton(onClick = { isConfirmingDelete = true }) {
                                        Icon(Icons.Filled.Delete, contentDescription = stringResource(UiRes.string.common_delete))
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    )
                },
            ) { insets ->
                ContentSwap(
                    targetState = uiState,
                    modifier = Modifier.fillMaxSize().padding(insets),
                    contentAlignment = Alignment.Center,
                    contentKey = { it::class },
                ) { state ->
                    when (state) {
                        is PostcardViewerUiState.Loading -> {
                            LoadingIndicator(Modifier.loadingDescription())
                        }

                        is PostcardViewerUiState.Loaded -> {
                            // On a folded device the canvas stays in one pane instead of crossing the fold.
                            HingeAwareOverlay {
                                PostcardViewerContent(
                                    document = state.document,
                                    slide = slide,
                                    onSlide = { slide = it },
                                    stickerUriMap = state.stickerUriMap,
                                    onPhotoTap = onOpenDay?.let { open -> { photo -> photo.takenAt?.let { open(it.dayTaken()) } } },
                                )
                            }
                        }

                        is PostcardViewerUiState.Unavailable -> {
                            CanvasMessage(
                                stringResource(Res.string.postcards_viewer_load_error),
                                stringResource(UiRes.string.common_back),
                                onNavigateBack,
                            )
                        }
                    }
                }
            }
        }
    }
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

/** The canvas to look at: slides to swipe through, and pinching to look closer. */
@Composable
fun PostcardViewerContent(
    document: PostcardDocument,
    stickerUriMap: Map<Uuid, String>,
    slide: Int,
    onSlide: (Int) -> Unit,
    onPhotoTap: ((CanvasElement.Photo) -> Unit)? = null,
) {
    val painter = rememberCanvasPainter()
    val images = rememberCanvasImages(document, stickerUriMap)
    val viewport = rememberCanvasViewportState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CanvasSurface(
                document = document,
                slide = slide,
                painter = painter,
                images = images,
                viewport = viewport,
                slidesInView = if (isWide) 2 else 1,
                onSlideChange = onSlide,
                modifier = Modifier.weight(1f),
                onElementTap = onPhotoTap?.let { open -> { element -> if (element is CanvasElement.Photo) open(element) } },
            )
            Presence(visible = document.frame.format == CanvasFormat.CAROUSEL, modifier = Modifier.fillMaxWidth()) {
                SlideStrip(
                    document = document,
                    slide = slide,
                    painter = painter,
                    images = images,
                    onSlide = {
                        viewport.isZoomed = false
                        onSlide(it)
                    },
                    onAddSlide = null,
                    modifier = Modifier.padding(bottom = Spacing.lg),
                )
            }
        }
    }
}
