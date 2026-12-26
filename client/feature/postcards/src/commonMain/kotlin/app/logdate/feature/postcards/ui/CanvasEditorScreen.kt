package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.logdate.ui.motion.ContentSwap
import kotlinx.datetime.LocalDate
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_left_out
import logdate.client.feature.postcards.generated.resources.postcards_not_photos
import logdate.client.feature.postcards.generated.resources.postcards_save_failed
import logdate.client.feature.postcards.generated.resources.postcards_unreadable
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_retry
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Makes a postcard or a carousel from photos, words, drawings and stickers.
 *
 * The editor fills the window and hides the app's navigation on every device. Work saves by itself, and
 * leaving goes back to where it was opened.
 *
 * @param onOpenDay opens the day a photo was taken, or null where there is no such screen
 * @param onPrint prints and mails a finished postcard, or null while that isn't offered
 */
@Composable
fun CanvasEditorScreen(
    target: PostcardEditorTarget = PostcardEditorTarget(),
    viewModel: CanvasEditorViewModel =
        koinViewModel(
            key = "CanvasEditor-${target.postcardId ?: "new"}",
            parameters = { parametersOf(target) },
        ),
    onClose: () -> Unit = {},
    onOpenDay: ((LocalDate) -> Unit)? = null,
    onPrint: ((String) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsState()
    val painter = rememberCanvasPainter()

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveNow() }

    CanvasEditorContent(state, viewModel, painter, onClose = { viewModel.close(onClose) }, onOpenDay = onOpenDay) { around ->
        CanvasShareScreen(
            document = state.document,
            stickerUris = state.stickerUriMap,
            painter = painter,
            images = around.images,
            slide = state.slide,
            onSlide = viewModel::showSlide,
            slides = around.slides,
            onBack = around.onBack,
            onCaption = viewModel::setCaption,
            onPrint = onPrint,
        )
    }
}

/** What a screen beside the editor takes over from it, so the same slides stay on screen. */
internal class AroundSlides(
    val images: CanvasImages,
    val slides: SlidesPosition,
    val onBack: () -> Unit,
)

/**
 * The editor with its preview, and the screen that shares what was made.
 *
 * @param sharing the share screen
 */
@Composable
internal fun CanvasEditorContent(
    state: CanvasEditorState,
    viewModel: CanvasEditorViewModel,
    painter: CanvasPainter,
    onClose: () -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
    sharing: @Composable (AroundSlides) -> Unit,
) {
    var place by rememberSaveable { mutableStateOf(EditorPlace.CANVAS) }
    // Kept here so every screen has the pictures already loaded, and leaves the open tool as it was.
    val images = rememberCanvasImages(state.document, state.stickerUriMap)
    val slides = remember { SlidesPosition() }
    var panel by rememberSaveable { mutableStateOf<EditorPanel?>(null) }

    ScreensAroundSlides(place, isDark = place == EditorPlace.PREVIEW) { shown ->
        when (shown) {
            EditorPlace.CANVAS -> {
                EditorOnSlides(
                    state = state,
                    viewModel = viewModel,
                    painter = painter,
                    images = images,
                    slides = slides,
                    panel = panel,
                    onPanel = { panel = it },
                    onClose = onClose,
                    onPreview = { place = EditorPlace.PREVIEW },
                    onShare = { place = EditorPlace.SHARING },
                    onOpenDay = onOpenDay,
                )
            }

            EditorPlace.PREVIEW -> {
                CanvasPreview(
                    document = state.document,
                    slide = state.slide,
                    painter = painter,
                    images = images,
                    onSlide = viewModel::showSlide,
                    onClose = { place = EditorPlace.CANVAS },
                    slides = slides,
                )
            }

            EditorPlace.SHARING -> {
                sharing(AroundSlides(images, slides, onBack = { place = EditorPlace.CANVAS }))
            }
        }
    }
}

/** What the editor shows around its slides. */
private enum class EditorPlace {
    CANVAS,
    PREVIEW,
    SHARING,
}

/** The editor itself, with its messages. */
@Composable
private fun EditorOnSlides(
    state: CanvasEditorState,
    viewModel: CanvasEditorViewModel,
    painter: CanvasPainter,
    images: CanvasImages,
    slides: SlidesPosition,
    panel: EditorPanel?,
    onPanel: (EditorPanel?) -> Unit,
    onClose: () -> Unit,
    onPreview: () -> Unit,
    onShare: () -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
) {
    val snackbars = remember { SnackbarHostState() }
    EditorNotices(state.notice, snackbars, onRetrySave = viewModel::saveNow, onShown = viewModel::clearNotice)
    EditorScaffold(snackbars, state, onClose) {
        EditorWorkspace(
            state = state,
            viewModel = viewModel,
            painter = painter,
            images = images,
            slides = slides,
            panel = panel,
            onPanel = onPanel,
            onClose = onClose,
            onPreview = onPreview,
            onShare = onShare,
            onOpenDay = onOpenDay,
        )
    }
}

/** The editor, or a way back when what was saved can't be read. A new canvas shows its slides while its photos are found. */
@Composable
private fun EditorScaffold(
    snackbars: SnackbarHostState,
    state: CanvasEditorState,
    onClose: () -> Unit,
    workspace: @Composable () -> Unit,
) {
    val insets = WindowInsets.safeDrawing.union(WindowInsets.ime)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars, Modifier.windowInsetsPadding(insets).padding(bottom = AboveToolbar)) },
        // The ground is shared with the preview and the share screen, which this fades into.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        ContentSwap(
            state.load == CanvasLoad.Unreadable,
            Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) { isUnreadable ->
            if (isUnreadable) {
                CanvasMessage(
                    stringResource(Res.string.postcards_unreadable),
                    stringResource(UiRes.string.common_back),
                    onClose,
                    Modifier.windowInsetsPadding(insets),
                )
            } else {
                workspace()
            }
        }
    }
}

/** Keeps messages clear of a toolbar at the bottom. */
private val AboveToolbar = 72.dp

@Composable
private fun EditorNotices(
    notice: EditorNotice?,
    snackbars: SnackbarHostState,
    onRetrySave: () -> Unit,
    onShown: () -> Unit,
) {
    LaunchedEffect(notice) {
        when (notice) {
            null -> {
                return@LaunchedEffect
            }

            is EditorNotice.PhotosLeftOut -> {
                snackbars.showSnackbar(getPluralString(Res.plurals.postcards_left_out, notice.count, notice.count))
            }

            is EditorNotice.NotPhotos -> {
                snackbars.showSnackbar(getPluralString(Res.plurals.postcards_not_photos, notice.count, notice.count))
            }

            EditorNotice.SaveFailed -> {
                val answer =
                    snackbars.showSnackbar(
                        getString(Res.string.postcards_save_failed),
                        actionLabel = getString(UiRes.string.common_retry),
                    )
                if (answer == SnackbarResult.ActionPerformed) onRetrySave()
            }
        }
        onShown()
    }
}
