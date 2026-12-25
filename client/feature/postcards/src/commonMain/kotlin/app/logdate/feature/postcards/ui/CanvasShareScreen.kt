@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import coil3.compose.LocalPlatformContext
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_fits_instagram
import logdate.client.feature.postcards.generated.resources.postcards_image_count
import logdate.client.feature.postcards.generated.resources.postcards_instagram_crops
import logdate.client.feature.postcards.generated.resources.postcards_make_failed
import logdate.client.feature.postcards.generated.resources.postcards_no_locations
import logdate.client.feature.postcards.generated.resources.postcards_print_and_mail
import logdate.client.feature.postcards.generated.resources.postcards_save_images
import logdate.client.feature.postcards.generated.resources.postcards_save_images_failed
import logdate.client.feature.postcards.generated.resources.postcards_saved_images
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_retry
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Shows the images a canvas becomes, and shares or saves them.
 *
 * @param onPrint prints and mails a postcard, from the image it was made into. Null while that isn't offered.
 */
@Composable
internal fun CanvasShareScreen(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    painter: CanvasPainter,
    onBack: () -> Unit,
    onPrint: ((String) -> Unit)? = null,
    viewModel: CanvasShareViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalPlatformContext.current
    LaunchedEffect(document) { viewModel.make(document, stickerUris, painter, context) }
    CanvasShareContent(
        document = document,
        state = state,
        painter = painter,
        images = rememberCanvasImages(document, stickerUris),
        onBack = onBack,
        onShare = { viewModel.share(document.title) },
        onSave = viewModel::save,
        onRetry = { viewModel.make(document, stickerUris, painter, context) },
        onPrint = onPrint,
    )
}

@Composable
internal fun CanvasShareContent(
    document: PostcardDocument,
    state: CanvasShareState,
    painter: CanvasPainter,
    images: CanvasImages,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: ((String) -> Unit)? = null,
) {
    // A carousel is several pictures, and a card has one front.
    val print = onPrint?.takeIf { document.frame.imageCount == 1 }?.let { open -> { state.imageUris?.firstOrNull()?.let(open) ?: Unit } }
    PlatformBackHandler(enabled = true, onBack = onBack)
    val count = document.frame.imageCount
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        pluralStringResource(Res.plurals.postcards_image_count, count, count),
                        modifier = Modifier.headingText(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiRes.string.common_back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { insets ->
        // One pane on a folded device, so no slide and no button sits on the fold.
        HingeAwareOverlay(Modifier.padding(insets)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (maxHeight < ShortHeight && maxWidth > maxHeight) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        SlidePreviews(document, painter, images, Modifier.weight(1f).fillMaxHeight())
                        Column(
                            Modifier.width(ControlsWidth).padding(horizontal = Spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            ShareNotes(document, painter)
                            ShareActions(state, onShare, onSave, onRetry, print)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.SpaceEvenly,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SlidePreviews(document, painter, images, Modifier.weight(1f, fill = false).fillMaxWidth())
                            ShareNotes(document, painter, Modifier.widthIn(max = ControlsMaxWidth).padding(horizontal = Spacing.lg))
                        }
                        ShareActions(
                            state,
                            onShare,
                            onSave,
                            onRetry,
                            print,
                            Modifier.widthIn(max = ControlsMaxWidth).padding(Spacing.lg),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlidePreviews(
    document: PostcardDocument,
    painter: CanvasPainter,
    images: CanvasImages,
    modifier: Modifier = Modifier,
) {
    val areas = document.slideAreas(painter.contentArea(document))
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ratio = areas.first().let { it.width / it.height }
        val nextShows = if (areas.size > 1) Spacing.lg else 0.dp
        val width = minOf((maxHeight - Spacing.lg * 2) * ratio, maxWidth - Spacing.lg * 2 - nextShows)
        LazyRow(
            contentPadding = PaddingValues(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(areas.size) { index ->
                val name = stringResource(Res.string.postcards_slide_number, index + 1, areas.size)
                Box(
                    Modifier
                        .width(width)
                        .aspectRatio(ratio)
                        .semantics { contentDescription = name }
                        .drawBehind { with(painter) { drawDocument(document, areas[index], images) } },
                )
            }
        }
    }
}

@Composable
private fun ShareNotes(
    document: PostcardDocument,
    painter: CanvasPainter,
    modifier: Modifier = Modifier,
) {
    val fits = document.frame.fitsInstagram(painter.contentArea(document))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ShareNote(
            if (fits) Icons.Outlined.CheckCircle else Icons.Outlined.Crop,
            stringResource(if (fits) Res.string.postcards_fits_instagram else Res.string.postcards_instagram_crops),
        )
        ShareNote(Icons.Outlined.LocationOff, stringResource(Res.string.postcards_no_locations))
    }
}

@Composable
private fun ShareActions(
    state: CanvasShareState,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isReady = state.imageUris != null
    Column(modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
        Presence(value = state.problem) { problem ->
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        if (problem == ShareProblem.NOT_MADE) {
                            Res.string.postcards_make_failed
                        } else {
                            Res.string.postcards_save_images_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick =
                        if (problem == ShareProblem.NOT_MADE) {
                            onRetry
                        } else {
                            onSave
                        },
                ) { Text(stringResource(UiRes.string.common_retry)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilledTonalButton(
                onClick = onSave,
                enabled = isReady && !state.isSaving && !state.isSaved,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).heightIn(min = ButtonHeight),
            ) {
                Text(
                    stringResource(if (state.isSaved) Res.string.postcards_saved_images else Res.string.postcards_save_images),
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = onShare,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).heightIn(min = ButtonHeight),
            ) {
                ContentSwap(isReady || state.problem != null, contentAlignment = Alignment.Center) { isDone ->
                    if (isDone) Text(stringResource(UiRes.string.common_share), maxLines = 1) else LoadingIndicator(Modifier.size(24.dp))
                }
            }
        }
        Presence(value = onPrint) { print ->
            FilledTonalButton(
                onClick = print,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonHeight),
            ) { Text(stringResource(Res.string.postcards_print_and_mail), textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun ShareNote(
    icon: ImageVector,
    text: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val ShortHeight = 480.dp
private val ControlsWidth = 340.dp
private val ControlsMaxWidth = 480.dp
private val ButtonHeight = 48.dp
