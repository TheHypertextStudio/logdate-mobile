package app.logdate.feature.postcards.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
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
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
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
internal class Workspace(
    val state: CanvasEditorState,
    val viewModel: CanvasEditorViewModel,
    val painter: CanvasPainter,
    val viewport: CanvasViewportState,
    val draft: WordsDraft,
    val photoColors: List<String>,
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
    slides: SlidesPosition,
    panel: EditorPanel?,
    onPanel: (EditorPanel?) -> Unit,
    onClose: () -> Unit,
    onPreview: () -> Unit,
    onShare: () -> Unit,
    onOpenDay: ((LocalDate) -> Unit)?,
) {
    val viewport = rememberCanvasViewportState(slides)
    val glide = rememberCanvasGlide(state.document, state.steps, painter)
    var replacing by remember { mutableStateOf<Uuid?>(null) }
    val spot = state.document.spotForWords(state.slide, painter.contentArea(state.document))
    val draft = rememberWordsDraft(state, newColor = painter.inkOver(state.document, spot))
    val photoColors = rememberPhotoColors(state.document)
    val work = Workspace(state, viewModel, painter, viewport, draft, photoColors, panel, replacing, onPanel, { replacing = it }, onOpenDay)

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
                    glide = glide,
                    viewModel = viewModel,
                    painter = painter,
                    images = images,
                    viewport = viewport,
                    isFrameResizable = panel == EditorPanel.SIZE,
                    onAddPhotos = { work.show(EditorPanel.MATERIAL) },
                )
            },
            topBar = { hasBack ->
                EditorTopBar(state.document.frame, topBar, isOverCanvas = viewport.isZoomed && hasBack, hasBack = hasBack)
            },
            backButton = { FloatingBackButton(onClose) },
            sideBar = { EditorSideBar(topBar, SurfaceChange(SurfaceEdge.END, isMain = work.open == null), Modifier.fillMaxHeight()) },
            strip = { use -> work.Strip(glide, images, use) },
            toolbar = { modifier, isVertical, place -> work.Tools(place, modifier, isVertical) },
            toolbarOrPanel = { modifier -> work.ToolsOrControls(modifier) },
            panel = { modifier, place -> work.SidePanel(place, modifier) },
        ),
        modifier = keys,
    )
}

@Composable
private fun Workspace.Strip(
    glide: CanvasGlide,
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
    // It fades where it is. The layout moves the slides into its place, so it never has to shrink or be cut off.
    // It leaves with the slides it had, also when it leaves because they became one postcard.
    val slides = glide.scene.takeIf { isShown && state.document.frame.format == CanvasFormat.CAROUSEL }
    Presence(value = slides?.let { it to state.document.frame.imageCount }, axis = PresenceAxis.None) { (scene, count) ->
        SlideStrip(
            scene = scene,
            count = count,
            isReshaping = glide.isReshaping,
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

/** What the surface under the canvas holds. */
internal sealed interface Held {
    /** The tools, or what can be done with [selected]. */
    data class Bar(
        val selected: CanvasElement?,
    ) : Held

    data class Controls(
        val open: OpenControls,
    ) : Held
}

/** What makes two things on the surface different ones. Another photo changes nothing in the toolbar. */
internal val Held.kind: Any
    get() =
        when (this) {
            is Held.Bar -> selected?.let { it::class } ?: Held.Bar::class
            is Held.Controls -> open
        }

@Composable
internal fun Held.look(): SurfaceLook =
    when (this) {
        is Held.Bar -> toolbarLook(isForSelection = selected != null)
        is Held.Controls -> panelLook()
    }

/** The main toolbar. It holds the tools, and while something is selected what can be done with that instead. */
@Composable
private fun Workspace.Tools(
    material: MaterialPlace,
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
) = Box(modifier, contentAlignment = Alignment.Center) {
    val change = SurfaceChange(if (isVertical) SurfaceEdge.START else SurfaceEdge.BOTTOM)
    HeldSurface(Held.Bar(state.selectedElement), Modifier, change, material = material, isVertical = isVertical)
}

@Composable
internal fun Workspace.ToolbarFor(
    bar: Held.Bar,
    material: MaterialPlace,
    isVertical: Boolean = false,
) = ToolbarActions(
    actions =
        bar.selected?.let { actionsFor(it).toolbarActions(it) }
            ?: toolActions(
                state = state,
                openTool = open?.tool,
                isMaterialOpen = material == MaterialPlace.ALWAYS,
                onTool = ::toggle,
                onArrange = viewModel::arrangeAgain,
            ),
    isVertical = isVertical,
    isForSelection = bar.selected != null,
)

/** The toolbar, which grows into what the open tool needs. */
@Composable
private fun Workspace.ToolsOrControls(modifier: Modifier) {
    val held = open?.let(Held::Controls) ?: Held.Bar(state.selectedElement)
    HeldSurface(held, Modifier.fillMaxHeight(MATERIAL_SHARE), SurfaceChange(SurfaceEdge.BOTTOM, isMain = true), modifier)
}

/** How much of the height under the canvas the photos and words to add take. */
private const val MATERIAL_SHARE = 0.8f
