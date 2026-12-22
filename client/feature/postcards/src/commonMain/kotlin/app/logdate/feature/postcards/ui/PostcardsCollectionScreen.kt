@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_empty
import logdate.client.feature.postcards.generated.resources.postcards_new
import logdate.client.feature.postcards.generated.resources.postcards_title
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.floor
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/** Every postcard and carousel made so far, each in its own shape. */
@Composable
fun PostcardsCollectionScreen(
    onBack: () -> Unit,
    onOpenPostcard: (Uuid) -> Unit,
    onCreateNew: () -> Unit,
    viewModel: PostcardsCollectionViewModel = koinViewModel(),
) {
    val shelf by viewModel.shelf.collectAsState()
    PostcardsCollectionContent(shelf, onBack, onOpenPostcard, onCreateNew)
}

@Composable
internal fun PostcardsCollectionContent(
    shelf: CanvasShelf?,
    onBack: () -> Unit,
    onOpenPostcard: (Uuid) -> Unit,
    onCreateNew: () -> Unit,
) {
    val background = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        containerColor = background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(Res.string.postcards_title),
                        modifier = Modifier.headingText(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(UiRes.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateNew) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(Res.string.postcards_new))
            }
        },
    ) { insets ->
        ContentSwap(
            targetState = shelf,
            modifier = Modifier.fillMaxSize().padding(insets),
            contentAlignment = Alignment.Center,
            contentKey = { it?.canvases?.isEmpty() },
        ) { shown ->
            when {
                shown == null -> {
                    LoadingIndicator(Modifier.loadingDescription())
                }

                shown.canvases.isEmpty() -> {
                    Text(
                        stringResource(Res.string.postcards_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> {
                    CanvasGrids(shown, onOpenPostcard)
                }
            }
        }
    }
}

/** One grid, or one on each side of the fold when the device is held like a book. */
@Composable
private fun CanvasGrids(
    shelf: CanvasShelf,
    onOpen: (Uuid) -> Unit,
) {
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val columns =
        when {
            windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) -> 4
            windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND) -> 3
            else -> 2
        }
    val (before, after) = splitPostcardsForBookPosture(shelf.canvases)
    FoldableBookLayout(
        minPaneWidth = MINIMUM_BOOK_PANE_WIDTH,
        startPane = { CanvasGrid(before, shelf.stickerUris, postcardGridColumnCountForBookPane(it.width, columns), onOpen) },
        endPane = { CanvasGrid(after, shelf.stickerUris, postcardGridColumnCountForBookPane(it.width, columns), onOpen) },
        standardContent = { CanvasGrid(shelf.canvases, shelf.stickerUris, columns, onOpen) },
    )
}

@Composable
private fun CanvasGrid(
    canvases: List<PostcardDocument>,
    stickerUris: Map<Uuid, String>,
    columns: Int,
    onOpen: (Uuid) -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        // Room at the end, so the New button never covers the last one.
        contentPadding = PaddingValues(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg, bottom = NEW_BUTTON_ROOM),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalItemSpacing = Spacing.md,
        modifier = Modifier.fillMaxSize(),
    ) {
        items(canvases, key = { it.id.toString() }) { document ->
            CanvasThumbnail(
                document,
                stickerUris,
                Modifier.fillMaxWidth(),
                matchHeightFirst = false,
                onClick = { onOpen(document.id) },
            )
        }
    }
}

internal fun <T> splitPostcardsForBookPosture(items: List<T>): Pair<List<T>, List<T>> {
    if (items.size <= 1) {
        return items to emptyList()
    }

    val startPaneCount = (items.size + 1) / 2
    return items.take(startPaneCount) to items.drop(startPaneCount)
}

internal fun postcardGridColumnCountForBookPane(
    paneWidth: Dp,
    requestedColumnCount: Int,
): Int {
    val paneColumnCount =
        floor(paneWidth.value / MINIMUM_BOOK_PANE_CARD_WIDTH.value)
            .toInt()
            .coerceAtLeast(MINIMUM_BOOK_PANE_COLUMN_COUNT)
    return paneColumnCount.coerceAtMost(
        requestedColumnCount.coerceAtLeast(MINIMUM_BOOK_PANE_COLUMN_COUNT),
    )
}

private val MINIMUM_BOOK_PANE_WIDTH = 320.dp
private val MINIMUM_BOOK_PANE_CARD_WIDTH = 220.dp
private const val MINIMUM_BOOK_PANE_COLUMN_COUNT = 1
private val NEW_BUTTON_ROOM = 96.dp
