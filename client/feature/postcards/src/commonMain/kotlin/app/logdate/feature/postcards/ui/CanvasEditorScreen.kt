package app.logdate.feature.postcards.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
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
import kotlin.uuid.Uuid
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
    var isSharing by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveNow() }

    ContentSwap(isSharing) { sharing ->
        if (sharing) {
            CanvasShareScreen(state.document, state.stickerUriMap, painter, onBack = { isSharing = false }, onPrint = onPrint)
        } else {
            CanvasEditorContent(state, viewModel, painter, onClose = {
                viewModel.close(onClose)
            }, onShare = { isSharing = true }, onOpenDay = onOpenDay)
        }
    }
}

/** The tool whose controls are open. */
internal enum class EditorPanel {
    SIZE,
    SLIDES,
    COLOR,
    MATERIAL,
}

/** What the space under the canvas holds. */
private sealed interface EditorControls {
    data class Words(
        val editing: TextEditing,
    ) : EditorControls

    data object Drawing : EditorControls

    data class Panel(
        val panel: EditorPanel,
    ) : EditorControls

    data object Selection : EditorControls

    data object Tools : EditorControls
}

@Composable
internal fun CanvasEditorContent(
    state: CanvasEditorState,
    viewModel: CanvasEditorViewModel,
    painter: CanvasPainter,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
) {
    val snackbars = remember { SnackbarHostState() }
    EditorNotices(state.notice, snackbars, onRetrySave = viewModel::saveNow, onShown = viewModel::clearNotice)
    // Kept here so the preview opens with every picture already loaded, and leaves the open tool as it was.
    val images = rememberCanvasImages(state.document, state.stickerUriMap)
    var panel by rememberSaveable { mutableStateOf<EditorPanel?>(null) }
    var isPreviewing by rememberSaveable { mutableStateOf(false) }

    ContentSwap(isPreviewing, Modifier.fillMaxSize()) { previewing ->
        if (previewing) {
            CanvasPreview(
                document = state.document,
                slide = state.slide,
                painter = painter,
                images = images,
                onSlide = viewModel::showSlide,
                onClose = { isPreviewing = false },
            )
        } else {
            EditorScaffold(snackbars, state, onClose) {
                EditorWorkspace(
                    state = state,
                    viewModel = viewModel,
                    painter = painter,
                    images = images,
                    panel = panel,
                    onPanel = { panel = it },
                    onClose = onClose,
                    onPreview = { isPreviewing = true },
                    onShare = onShare,
                    onOpenDay = onOpenDay,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorScaffold(
    snackbars: SnackbarHostState,
    state: CanvasEditorState,
    onClose: () -> Unit,
    workspace: @Composable () -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { insets ->
        ContentSwap(
            state.load,
            Modifier
                .fillMaxSize()
                .padding(insets)
                .consumeWindowInsets(insets)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) { load ->
            when (load) {
                CanvasLoad.Preparing -> {
                    LoadingIndicator(Modifier.loadingDescription())
                }

                CanvasLoad.Unreadable -> {
                    CanvasMessage(
                        stringResource(Res.string.postcards_unreadable),
                        stringResource(UiRes.string.common_back),
                        onClose,
                    )
                }

                CanvasLoad.Ready -> {
                    workspace()
                }
            }
        }
    }
}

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

/** The canvas and everything around it, arranged for the window and any fold through it. */
@Composable
private fun EditorWorkspace(
    state: CanvasEditorState,
    viewModel: CanvasEditorViewModel,
    painter: CanvasPainter,
    images: CanvasImages,
    panel: EditorPanel?,
    onPanel: (EditorPanel?) -> Unit,
    onClose: () -> Unit,
    onPreview: () -> Unit,
    onShare: () -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
) {
    val viewport = rememberCanvasViewportState()
    val haptics = rememberLogDateHaptics()
    val canShow = state.document.elements.isNotEmpty()
    val content = painter.contentArea(state.document)
    val wordsSpot = state.document.spotForWords(state.slide, content)
    val draft = rememberWordsDraft(state, newColor = painter.inkOver(state.document, wordsSpot))
    var replacing by remember { mutableStateOf<Uuid?>(null) }
    val controls = state.controls(panel)

    fun finishWords() {
        val isCaption = state.textEditing is TextEditing.Caption
        val words =
            draft.text.text
                .toString()
                .trim()
        if (words.isEmpty() && !isCaption) {
            viewModel.cancelTextEditing()
        } else {
            viewModel.confirmTextEditing(words, draft.font, draft.color, draft.size, wordsSpot.x, wordsSpot.y)
        }
    }

    /** Keeps words that are still being typed when another screen takes the editor's place. */
    fun leaveFor(open: () -> Unit) {
        if (state.textEditing != null) finishWords()
        open()
    }

    fun openPanel(next: EditorPanel?) {
        onPanel(next)
        replacing = null
    }

    fun stepBack() {
        when (controls) {
            is EditorControls.Words -> viewModel.cancelTextEditing()
            EditorControls.Drawing -> viewModel.setActiveTool(CanvasTool.SELECT)
            is EditorControls.Panel -> openPanel(null)
            EditorControls.Selection -> viewModel.selectElement(null)
            EditorControls.Tools -> onClose()
        }
    }
    PlatformBackHandler(enabled = true, onBack = ::stepBack)

    val topBar: @Composable (Modifier) -> Unit = { modifier ->
        EditorTopBar(
            frame = state.document.frame,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            isSizeOpen = panel == EditorPanel.SIZE,
            onBack = onClose,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onSize = {
                viewModel.selectElement(null)
                openPanel(EditorPanel.SIZE.takeIf { panel != it })
            },
            canShow = canShow,
            onPreview = { leaveFor(onPreview) },
            onShare = { leaveFor(onShare) },
            modifier = modifier,
        )
    }

    val canvas: @Composable (Modifier) -> Unit = { modifier ->
        EditorCanvas(
            state = state,
            viewModel = viewModel,
            painter = painter,
            images = images,
            viewport = viewport,
            isFrameResizable = panel == EditorPanel.SIZE,
            onAddPhotos = { openPanel(EditorPanel.MATERIAL) },
            modifier = modifier,
        )
    }

    val strip: @Composable (Modifier) -> Unit = { modifier ->
        val isShown =
            state.document.frame.format == CanvasFormat.CAROUSEL &&
                (controls == EditorControls.Tools || controls == EditorControls.Selection || panel == EditorPanel.SLIDES)
        Presence(visible = isShown, modifier = modifier) {
            SlideStrip(
                document = state.document,
                slide = state.slide,
                painter = painter,
                images = images,
                onSlide = {
                    viewport.isZoomed = false
                    viewModel.showSlide(it)
                },
                onAddSlide = { viewModel.addSlide(painter::size) },
            )
        }
    }

    val material: @Composable (Modifier, Boolean) -> Unit = { modifier, isAlwaysOpen ->
        MaterialPanel(
            day = state.day,
            allPhotos = state.allPhotos,
            stickers = state.shelfStickers,
            usedUris =
                remember(state.document.elements) {
                    state.document.elements
                        .filterIsInstance<CanvasElement.Photo>()
                        .mapTo(mutableSetOf()) { it.mediaUri }
                },
            isReplacing = replacing != null,
            onPhoto = { photo: MemoryPhoto ->
                val photoToReplace = replacing
                if (photoToReplace != null) {
                    viewModel.replacePhoto(photoToReplace, photo)
                    openPanel(null)
                } else {
                    viewModel.addPhoto(photo, viewport.center.x, viewport.center.y)
                }
            },
            onWords = { viewModel.addWords(it, painter.inkOver(state.document, wordsSpot), wordsSpot.x, wordsSpot.y) },
            onSticker = { viewModel.addSticker(it.id, viewport.center.x, viewport.center.y) },
            onClose = if (isAlwaysOpen) null else ({ openPanel(null) }),
            modifier = modifier,
        )
    }

    val tools: @Composable (Modifier, Boolean, Dp) -> Unit = { modifier, hasMaterialBeside, materialHeight ->
        ContentSwap(controls, modifier, contentAlignment = Alignment.BottomCenter, contentKey = { it.key(hasMaterialBeside) }) { shown ->
            when (shown) {
                is EditorControls.Words -> {
                    WordsPanel(draft, isCaption = shown.editing is TextEditing.Caption, fonts = painter.fonts, onDone = ::finishWords)
                }

                EditorControls.Drawing -> {
                    DrawPanel(
                        tool = state.drawingTool,
                        color = state.strokeColor,
                        onInk = viewModel::setInkTool,
                        onShape = viewModel::setShapeKind,
                        onColor = viewModel::setStrokeColor,
                        onDone = { viewModel.setActiveTool(CanvasTool.SELECT) },
                    )
                }

                EditorControls.Selection -> {
                    Presence(value = state.selectedElement, axis = PresenceAxis.None) { element ->
                        SelectionPanel(
                            element,
                            SelectionActions(
                                onPresentation = { viewModel.setPresentation(element.id, it) },
                                onCaption = { viewModel.startCaptionEditing(element.id) },
                                onReplace = {
                                    openPanel(EditorPanel.MATERIAL)
                                    replacing = element.id
                                },
                                onOpenDay =
                                    (element as? CanvasElement.Photo)?.takenAt?.dayTaken()?.let { day ->
                                        onOpenDay?.let { open -> { open(day) } }
                                    },
                                onEditWords = { viewModel.startTextEditing(element.id) },
                                onToFront = viewModel::bringSelectedToFront,
                                onRemove = viewModel::deleteSelectedElement,
                            ),
                        )
                    }
                }

                is EditorControls.Panel if shown.panel == EditorPanel.SIZE -> {
                    SizePanel(
                        document = state.document,
                        onFormat = { viewModel.setFormat(it, content) },
                        onSize = { viewModel.setSize(it, content) },
                        onTitle = viewModel::setTitle,
                        guides = state.guides,
                        onGuide = viewModel::setGuide,
                        onDone = { openPanel(null) },
                    )
                }

                is EditorControls.Panel if shown.panel == EditorPanel.SLIDES -> {
                    SlidesPanel(
                        frame = state.document.frame,
                        slide = state.slide,
                        onMove = {
                            haptics.detentTick()
                            viewModel.moveSlide(state.slide, it, painter::size)
                        },
                        onRemove = { viewModel.removeSlide(state.slide, painter::size) },
                        onArrangeAgain = viewModel::arrangeAgain,
                        onDone = { openPanel(null) },
                    )
                }

                is EditorControls.Panel if shown.panel == EditorPanel.COLOR -> {
                    BackgroundPanel(
                        selected = (state.document.background as? CanvasBackground.SolidColor)?.value,
                        onColor = viewModel::setBackground,
                        onDone = { openPanel(null) },
                    )
                }

                is EditorControls.Panel if !hasMaterialBeside -> {
                    material(Modifier.fillMaxWidth().height(materialHeight), false)
                }

                else -> {
                    EditorToolbar(
                        toolActions(
                            state = state,
                            hasMaterialBeside = hasMaterialBeside,
                            onPanel = ::openPanel,
                            onText = { viewModel.startTextEditing() },
                            onDraw = { viewModel.setActiveTool(CanvasTool.INK) },
                            onArrange = viewModel::arrangeAgain,
                        ),
                    )
                }
            }
        }
    }

    val root = remember { FocusRequester() }
    LaunchedEffect(Unit) { root.requestFocus() }
    val keys =
        Modifier
            .onKeyEvent { event ->
                viewModel.onEditorKey(
                    event,
                    state,
                    onEscape = ::stepBack.takeIf { controls != EditorControls.Tools },
                    onAdd = { openPanel(EditorPanel.MATERIAL) },
                    onPreview = { if (canShow) onPreview() },
                )
            }.focusRequester(root)
            .focusable()

    EditorLayout(
        EditorParts(topBar, canvas, canvasHeight = { state.document.heightAcross(it, content) }, strip, material, tools),
        isMaterialOpen = panel == EditorPanel.MATERIAL,
        modifier = keys,
    )
}

private fun CanvasEditorState.controls(panel: EditorPanel?): EditorControls =
    when {
        textEditing != null -> EditorControls.Words(textEditing)
        drawingTool != null -> EditorControls.Drawing
        panel != null -> EditorControls.Panel(panel)
        selectedElement != null -> EditorControls.Selection
        else -> EditorControls.Tools
    }

/** Controls that look the same share a key, so nothing animates between them. */
private fun EditorControls.key(hasMaterialBeside: Boolean): Any =
    if (hasMaterialBeside && this == EditorControls.Panel(EditorPanel.MATERIAL)) EditorControls.Tools else this
