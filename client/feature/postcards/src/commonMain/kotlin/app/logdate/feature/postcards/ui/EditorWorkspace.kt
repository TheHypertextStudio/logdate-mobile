package app.logdate.feature.postcards.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onKeyEvent
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

/** A panel someone opened. Writing and drawing open their own. */
internal enum class EditorPanel {
    SIZE,
    SLIDES,
    BACKGROUND,
    MATERIAL,
}

/** The controls that are open. */
internal sealed interface OpenControls {
    data class Words(
        val editing: TextEditing,
    ) : OpenControls

    data object Drawing : OpenControls

    data class Panel(
        val panel: EditorPanel,
    ) : OpenControls
}

/** The controls that are open, or null when there is only the toolbar. Drawing on the background is part of its panel. */
internal fun CanvasEditorState.openControls(panel: EditorPanel?): OpenControls? =
    when {
        textEditing != null -> OpenControls.Words(textEditing)
        isDrawingOnBackground -> OpenControls.Panel(EditorPanel.BACKGROUND)
        drawingTool != null -> OpenControls.Drawing
        else -> panel?.let(OpenControls::Panel)
    }

private val OpenControls.tool: EditorTool?
    get() =
        when (this) {
            is OpenControls.Words -> {
                EditorTool.TEXT
            }

            OpenControls.Drawing -> {
                EditorTool.DRAW
            }

            is OpenControls.Panel -> {
                when (panel) {
                    EditorPanel.SIZE -> null
                    EditorPanel.SLIDES -> EditorTool.SLIDES
                    EditorPanel.BACKGROUND -> EditorTool.BACKGROUND
                    EditorPanel.MATERIAL -> EditorTool.ADD
                }
            }
        }

/** Everything the editor's controls work on together. */
@Stable
private class Workspace(
    val state: CanvasEditorState,
    val viewModel: CanvasEditorViewModel,
    val painter: CanvasPainter,
    val viewport: CanvasViewportState,
    val draft: WordsDraft,
    val panel: EditorPanel?,
    val replacing: Uuid?,
    private val onPanel: (EditorPanel?) -> Unit,
    private val onReplacing: (Uuid?) -> Unit,
    private val onOpenDay: ((LocalDate) -> Unit)?,
) {
    val content = painter.contentArea(state.document)
    val wordsSpot: Offset = state.document.spotForWords(state.slide, content)
    val open: OpenControls? = state.openControls(panel)
    val canShow: Boolean = state.isReady && !state.document.isBlank

    fun show(next: EditorPanel?) {
        onPanel(next)
        onReplacing(null)
    }

    fun finishWords() {
        val editing = state.textEditing ?: return
        val words =
            draft.text.text
                .toString()
                .trim()
        if (words.isEmpty() && editing !is TextEditing.Caption) {
            viewModel.cancelTextEditing()
        } else {
            viewModel.confirmTextEditing(words, draft.font, draft.color, draft.size, wordsSpot.x, wordsSpot.y)
        }
    }

    /** Closes whatever is open and keeps what was made with it. */
    fun closeTools() {
        finishWords()
        viewModel.setActiveTool(CanvasTool.SELECT)
        show(null)
    }

    /** Opens [tool] in place of any other, or closes it when it was open. */
    fun toggle(tool: EditorTool) {
        val wasOpen = open?.tool == tool
        closeTools()
        if (wasOpen) return
        when (tool) {
            EditorTool.ADD -> show(EditorPanel.MATERIAL)
            EditorTool.TEXT -> viewModel.startTextEditing()
            EditorTool.DRAW -> viewModel.startDrawing(DrawingLayer.FRONT)
            EditorTool.SLIDES -> show(EditorPanel.SLIDES)
            EditorTool.BACKGROUND -> show(EditorPanel.BACKGROUND)
        }
    }

    fun toggleSize() {
        val wasOpen = panel == EditorPanel.SIZE
        closeTools()
        viewModel.selectElement(null)
        if (!wasOpen) show(EditorPanel.SIZE)
    }

    /** Goes back one step inside the editor. Returns false when there is nothing left to close. */
    fun stepBack(): Boolean {
        when {
            state.textEditing != null -> viewModel.cancelTextEditing()
            open != null -> closeTools()
            state.selectedElementId != null -> viewModel.selectElement(null)
            else -> return false
        }
        return true
    }

    fun placePhoto(photo: MemoryPhoto) {
        val replaced = replacing
        if (replaced != null) {
            viewModel.replacePhoto(replaced, photo)
            show(null)
        } else {
            viewModel.addPhoto(photo, viewport.center.x, viewport.center.y)
        }
    }

    fun actionsFor(element: CanvasElement) =
        SelectionActions(
            onPresentation = { viewModel.setPresentation(element.id, it) },
            onCaption = { viewModel.startCaptionEditing(element.id) },
            onReplace = {
                show(EditorPanel.MATERIAL)
                onReplacing(element.id)
            },
            onOpenDay =
                (element as? CanvasElement.Photo)?.takenAt?.dayTaken()?.let { day ->
                    onOpenDay?.let { open -> { open(day) } }
                },
            onEditWords = { viewModel.startTextEditing(element.id) },
            onToFront = viewModel::bringSelectedToFront,
            onRemove = viewModel::deleteSelectedElement,
            onDone = { viewModel.selectElement(null) },
        )

    val drawing =
        DrawingActions(viewModel::setInkTool, viewModel::setShapeKind, viewModel::setStrokeSize, viewModel::setStrokeColor)
}

/** The canvas and everything around it, arranged for the window and any fold through it. */
@Composable
internal fun EditorWorkspace(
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
    var replacing by remember { mutableStateOf<Uuid?>(null) }
    val spot = state.document.spotForWords(state.slide, painter.contentArea(state.document))
    val draft = rememberWordsDraft(state, newColor = painter.inkOver(state.document, spot))
    val work = Workspace(state, viewModel, painter, viewport, draft, panel, replacing, onPanel, { replacing = it }, onOpenDay)

    fun stepBack() {
        if (!work.stepBack()) onClose()
    }
    PlatformBackHandler(enabled = true, onBack = ::stepBack)

    val topBar =
        TopBarActions(
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            canShow = work.canShow,
            isSizeOpen = panel == EditorPanel.SIZE,
            onBack = onClose,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onSize = work::toggleSize,
            // Words that are still being typed are kept when another screen takes the editor's place.
            onPreview = {
                work.finishWords()
                onPreview()
            },
            onShare = {
                work.finishWords()
                onShare()
            },
        )
    val root = remember { FocusRequester() }
    LaunchedEffect(Unit) { root.requestFocus() }
    val keys =
        Modifier
            .onKeyEvent { event ->
                viewModel.onEditorKey(
                    event,
                    state,
                    onEscape = ::stepBack.takeIf { work.open != null || state.selectedElementId != null },
                    onAdd = { work.show(EditorPanel.MATERIAL) },
                    onPreview = { if (work.canShow) onPreview() },
                )
            }.focusRequester(root)
            .focusable()

    EditorLayout(
        EditorParts(
            viewport = viewport,
            canvasHeight = { state.document.heightAcross(it, work.content) },
            canvas = {
                EditorCanvas(
                    state = state,
                    viewModel = viewModel,
                    painter = painter,
                    images = images,
                    viewport = viewport,
                    isFrameResizable = panel == EditorPanel.SIZE,
                    onAddPhotos = { work.show(EditorPanel.MATERIAL) },
                )
            },
            topBar = { hasBack -> EditorTopBar(state.document.frame, topBar, isOverCanvas = viewport.isZoomed, hasBack = hasBack) },
            backButton = { FloatingBackButton(onClose) },
            sideBar = { EditorSideBar(topBar, Modifier.fillMaxHeight()) },
            strip = { use -> work.Strip(images, use) },
            toolbar = { modifier, isVertical, place -> work.Tools(place, modifier, isVertical) },
            toolbarOrPanel = { modifier -> work.ToolsOrControls(modifier) },
            panel = { modifier, place -> work.SidePanel(place, modifier) },
        ),
        modifier = keys,
    )
}

@Composable
private fun Workspace.Strip(
    images: CanvasImages,
    use: StripUse,
) {
    val isArranging = open == OpenControls.Panel(EditorPanel.SLIDES)
    val isShown =
        when (use) {
            StripUse.ALWAYS -> true
            StripUse.BETWEEN_TOOLS -> open == null || isArranging
            StripUse.ARRANGING_SLIDES -> isArranging
        }
    Presence(visible = isShown && state.document.frame.format == CanvasFormat.CAROUSEL) {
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

@Composable
private fun Workspace.Tools(
    material: MaterialPlace,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) = CanvasToolbar(
    selected = state.selectedElement,
    tools =
        toolActions(
            state = state,
            openTool = open?.tool,
            isMaterialOpen = material == MaterialPlace.ALWAYS,
            onTool = ::toggle,
            onArrange = viewModel::arrangeAgain,
        ),
    selectionActions = ::actionsFor,
    modifier = modifier,
    isVertical = isVertical,
)

/** The toolbar, or in its place what the open tool needs. */
@Composable
private fun Workspace.ToolsOrControls(modifier: Modifier) {
    Controls(open, Modifier.fillMaxHeight(MATERIAL_SHARE), modifier, Alignment.BottomCenter) { Tools(MaterialPlace.WITH_TOOLS) }
}

/** What the open tool needs, beside the canvas. Photos and words to add take the rest of the height where they always show. */
@Composable
private fun Workspace.SidePanel(
    material: MaterialPlace,
    modifier: Modifier,
) {
    val isMaterialOpen = material == MaterialPlace.ALWAYS
    val shown = open?.takeUnless { isMaterialOpen && it == OpenControls.Panel(EditorPanel.MATERIAL) }
    Presence(visible = isMaterialOpen || shown != null, axis = PresenceAxis.Horizontal) {
        Column(modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(value = shown) { controls ->
                Controls(controls, Modifier.fillMaxSize())
            }
            Presence(visible = isMaterialOpen, modifier = Modifier.weight(1f, fill = isMaterialOpen)) {
                Material(Modifier.fillMaxSize(), onClose = null)
            }
        }
    }
}

/**
 * What the open tool needs, fading over as another one opens.
 *
 * @param materialModifier sizes the photos and words to add, which would take all the room there is
 * @param whenClosed shows while no tool is open
 */
@Composable
private fun Workspace.Controls(
    open: OpenControls?,
    materialModifier: Modifier,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopStart,
    whenClosed: @Composable () -> Unit = {},
) {
    val haptics = rememberLogDateHaptics()
    ContentSwap(open, modifier, contentAlignment = alignment) { controls ->
        when (controls) {
            null -> {
                whenClosed()
            }

            is OpenControls.Words -> {
                WordsPanel(draft, isCaption = controls.editing is TextEditing.Caption, fonts = painter.fonts, onDone = ::finishWords)
            }

            OpenControls.Drawing -> {
                DrawPanel(state, drawing, onDone = ::closeTools)
            }

            OpenControls.Panel(EditorPanel.SIZE) -> {
                SizePanel(
                    document = state.document,
                    onFormat = { viewModel.setFormat(it, content) },
                    onSize = { viewModel.setSize(it, content) },
                    onTitle = viewModel::setTitle,
                    guides = state.guides,
                    onGuide = viewModel::setGuide,
                    onDone = ::closeTools,
                )
            }

            OpenControls.Panel(EditorPanel.SLIDES) -> {
                SlidesPanel(
                    frame = state.document.frame,
                    slide = state.slide,
                    onMove = {
                        haptics.detentTick()
                        viewModel.moveSlide(state.slide, it, painter::size)
                    },
                    onRemove = { viewModel.removeSlide(state.slide, painter::size) },
                    onArrangeAgain = viewModel::arrangeAgain,
                    onDone = ::closeTools,
                )
            }

            OpenControls.Panel(EditorPanel.BACKGROUND) -> {
                BackgroundPanel(
                    state,
                    BackgroundActions(
                        onBackground = viewModel::setBackground,
                        onAdjust = viewModel::adjustBackground,
                        onLetGo = viewModel::endContinuousEdit,
                        onDrawing = { isDrawing ->
                            show(EditorPanel.BACKGROUND)
                            if (isDrawing) viewModel.startDrawing(DrawingLayer.BACKGROUND) else viewModel.setActiveTool(CanvasTool.SELECT)
                        },
                        onClearDrawing = viewModel::clearBackgroundDrawing,
                        drawing = drawing,
                    ),
                    onDone = ::closeTools,
                )
            }

            else -> {
                Material(materialModifier.fillMaxWidth(), onClose = ::closeTools)
            }
        }
    }
}

@Composable
private fun Workspace.Material(
    modifier: Modifier,
    onClose: (() -> Unit)?,
) = MaterialPanel(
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
    onPhoto = ::placePhoto,
    onWords = { viewModel.addWords(it, painter.inkOver(state.document, wordsSpot), wordsSpot.x, wordsSpot.y) },
    onSticker = { viewModel.addSticker(it.id, viewport.center.x, viewport.center.y) },
    onClose = onClose,
    modifier = modifier,
)

/** How much of the height under the canvas the photos and words to add take. */
private const val MATERIAL_SHARE = 0.8f
