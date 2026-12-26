package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.StrokeSize
import app.logdate.feature.postcards.model.reformatted
import app.logdate.feature.postcards.model.resized
import app.logdate.feature.postcards.model.withDimensions
import app.logdate.feature.postcards.model.withPresentation
import app.logdate.feature.postcards.model.withSlideAfter
import app.logdate.feature.postcards.model.withSlideMoved
import app.logdate.feature.postcards.model.withTransform
import app.logdate.feature.postcards.model.withoutSlide
import app.logdate.shared.model.PhotoPresentation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_untitled
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

/**
 * Edits one canvas: what is on it, what it is exported as, and its undo history. Changes save by themselves.
 *
 * @param nameless The name stored for a canvas without a title.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class CanvasEditorViewModel(
    target: PostcardEditorTarget,
    postcardRepository: PostcardRepository,
    private val stickerRepository: StickerRepository,
    private val memories: CanvasMemories,
    private val guideSettings: CanvasGuideSettings,
    nameless: suspend () -> String = { getString(Res.string.postcards_untitled) },
) : ViewModel() {
    private val arranger = CanvasArranger(memories)
    private val opener = CanvasOpener(target, postcardRepository, arranger)
    private val saver = CanvasSaver(postcardRepository, nameless)
    private val _state = MutableStateFlow(CanvasEditorState(document = opener.newDocument(), load = CanvasLoad.Preparing))
    val state: StateFlow<CanvasEditorState> = _state.asStateFlow()

    private val history = CanvasHistory()
    private var isEditingContinuously = false

    /** Moves, resizes and turns one element, by dragging or one step at a time. */
    val elementActions = CanvasElementActions(onBegin = ::beginGesture, onMove = ::moveElement, onTransform = ::transformElement)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    init {
        viewModelScope.launch { open() }
        observeStickers()
        memories.observeAllPhotos().onEach { photos -> _state.update { it.copy(allPhotos = photos) } }.launchIn(viewModelScope)
        observeDay()
        guideSettings.guides.onEach { guides -> _state.update { it.copy(guides = guides) } }.launchIn(viewModelScope)
        saveAfterChanges()
    }

    // --- Opening ---

    private suspend fun open() {
        val opened = opener.open(_state.value.document)
        _state.update {
            it.copy(
                document = opened.document ?: it.document,
                steps = it.steps + 1,
                load = if (opened.document == null) CanvasLoad.Unreadable else CanvasLoad.Ready,
                isSaved = opened.isSaved,
                notice = opened.notice,
            )
        }
    }

    private fun observeStickers() {
        stickerRepository
            .observeStickers()
            .onEach { stickers ->
                val items = stickers.map { StickerShelfItem(id = it.id, imageUri = it.artwork.uri, label = it.label) }
                val uris = stickers.associate { it.id to it.artwork.uri }
                _state.update { it.copy(shelfStickers = items, stickerUriMap = uris) }
            }.launchIn(viewModelScope)
    }

    /** Follows the day in view: the day of the selected photo, then of the current slide, then of the canvas. */
    private fun observeDay() {
        state
            .map { it.dayInView() }
            .distinctUntilChanged()
            .flatMapLatest { day -> if (day == null) flowOf(null) else memories.observeDay(day) }
            .onEach { material -> _state.update { it.copy(day = material) } }
            .launchIn(viewModelScope)
    }

    // --- Changing what is on the canvas ---

    fun addPhoto(
        photo: MemoryPhoto,
        centerX: Float,
        centerY: Float,
    ) {
        val ratio = photo.aspectRatio
        if (ratio != null) {
            place(photo, ratio, centerX, centerY)
        } else {
            viewModelScope.launch { place(photo, memories.withShapes(listOf(photo)).single().aspectRatio ?: 1f, centerX, centerY) }
        }
    }

    private fun place(
        photo: MemoryPhoto,
        ratio: Float,
        centerX: Float,
        centerY: Float,
    ) {
        val edge = _state.value.document.frame.width * NEW_PHOTO_SHARE
        add { zIndex -> photo.toElement(ratio, edge, centerX, centerY, zIndex) }
    }

    /** Swaps the picture in the photo [elementId]. Its place, size and presentation stay. */
    fun replacePhoto(
        elementId: Uuid,
        photo: MemoryPhoto,
    ) = edit {
        changePhoto(elementId) { it.showing(photo) }
    }

    /** Frames a photo or takes its frame off. The picture itself stays where it is. */
    fun setPresentation(
        elementId: Uuid,
        presentation: PhotoPresentation,
    ) = edit {
        changePhoto(elementId) { photo ->
            if (photo.presentation == presentation) return@changePhoto photo
            photo.withPresentation(presentation)
        }
    }

    /** Puts words from a day on the canvas. */
    fun addWords(
        words: String,
        color: String,
        centerX: Float,
        centerY: Float,
    ) = addText(words.trim(), FontChoice.CAVEAT.id, color, DEFAULT_TEXT_SIZE, centerX, centerY)

    /** Adds a finished stroke or shape, over everything else or on the background. */
    fun addDrawing(element: CanvasElement) =
        when (_state.value.drawingLayer) {
            DrawingLayer.FRONT -> edit(isStep = false) { copy(elements = elements + element.withZIndex(nextZIndex)) }
            DrawingLayer.BACKGROUND -> edit(isStep = false) { copy(backgroundDrawing = backgroundDrawing + element) }
        }

    /** Removes the strokes and shapes [isTouched] picks out of the layer being drawn on. One drag is one undo. */
    fun erase(isTouched: (CanvasElement) -> Boolean) =
        editContinuously {
            when (_state.value.drawingLayer) {
                DrawingLayer.FRONT -> copy(elements = elements.filterNot { it.isDrawn && isTouched(it) })
                DrawingLayer.BACKGROUND -> copy(backgroundDrawing = backgroundDrawing.filterNot(isTouched))
            }
        }

    fun clearBackgroundDrawing() = edit { copy(backgroundDrawing = emptyList()) }

    fun addSticker(
        stickerRef: Uuid,
        centerX: Float,
        centerY: Float,
    ) = add { zIndex -> stickerElement(stickerRef, centerX, centerY, zIndex) }

    fun selectElement(elementId: Uuid?) {
        _state.update { it.copy(selectedElementId = elementId) }
    }

    fun deleteSelectedElement() {
        val selected = _state.value.selectedElementId ?: return
        edit { copy(elements = elements.filterNot { it.id == selected }) }
        selectElement(null)
    }

    /** Draws the selected element over everything else. */
    fun bringSelectedToFront() {
        val selected = _state.value.selectedElementId ?: return
        edit { withOnTop(selected) }
    }

    /**
     * Records one undo entry at the start of a drag, pinch or rotate gesture.
     * Call this once before the first [moveElement] or [transformElement] of the gesture.
     */
    fun beginGesture() = pushUndo()

    /** Moves an element. Call [beginGesture] once at the start of the gesture. */
    fun moveElement(
        elementId: Uuid,
        dx: Float,
        dy: Float,
    ) = changeTransform(elementId) { it.copy(x = it.x + dx, y = it.y + dy) }

    /** Scales and turns an element. Call [beginGesture] once at the start of the gesture. */
    fun transformElement(
        elementId: Uuid,
        scaleDelta: Float,
        rotationDelta: Float,
    ) = changeTransform(elementId) {
        it.copy(
            scaleX = (it.scaleX * scaleDelta).coerceIn(ELEMENT_SCALE),
            scaleY = (it.scaleY * scaleDelta).coerceIn(ELEMENT_SCALE),
            rotation = it.rotation + rotationDelta,
        )
    }

    fun setBackground(background: CanvasBackground) = edit { copy(background = background) }

    /** Sets the background while a slider moves. Call [endContinuousEdit] once it is let go. */
    fun adjustBackground(background: CanvasBackground) = editContinuously { copy(background = background) }

    // --- Words ---

    fun startTextEditing(elementId: Uuid? = null) {
        _state.update { it.copy(textEditing = elementId?.let(TextEditing::Existing) ?: TextEditing.New, activeTool = CanvasTool.SELECT) }
    }

    fun startCaptionEditing(photoId: Uuid) {
        _state.update { it.copy(textEditing = TextEditing.Caption(photoId)) }
    }

    fun cancelTextEditing() {
        _state.update { it.copy(textEditing = null) }
    }

    /** Applies the text editor's words to whatever was being edited. */
    fun confirmTextEditing(
        content: String,
        fontFamily: String,
        color: String,
        fontSize: Float,
        centerX: Float = 0f,
        centerY: Float = 0f,
    ) {
        when (val editing = _state.value.textEditing) {
            null -> {
                return
            }

            TextEditing.New -> {
                addText(content, fontFamily, color, fontSize, centerX, centerY)
            }

            is TextEditing.Existing -> {
                edit {
                    changeText(
                        editing.elementId,
                    ) { it.copy(content = content, fontFamily = fontFamily, color = color, fontSize = fontSize) }
                }
            }

            is TextEditing.Caption -> {
                edit { changePhoto(editing.photoId) { it.copy(caption = content) } }
            }
        }
        _state.update { it.copy(textEditing = null) }
    }

    private fun addText(
        content: String,
        fontFamily: String,
        color: String,
        fontSize: Float,
        centerX: Float,
        centerY: Float,
    ) = add { zIndex -> wordsElement(content, fontFamily, color, fontSize, centerX, centerY, zIndex) }

    // --- Tools ---

    fun setActiveTool(tool: CanvasTool) {
        _state.update { it.copy(activeTool = tool, selectedElementId = if (tool == CanvasTool.SELECT) it.selectedElementId else null) }
        if (tool == CanvasTool.SELECT) _state.update { it.copy(drawingLayer = DrawingLayer.FRONT) }
    }

    /** Starts drawing on [layer], with a pen if the eraser was used last. */
    fun startDrawing(layer: DrawingLayer) {
        _state.update {
            it.copy(
                activeTool = CanvasTool.INK,
                inkTool = if (it.inkTool == InkTool.ERASER) InkTool.PEN else it.inkTool,
                drawingLayer = layer,
                selectedElementId = null,
            )
        }
    }

    fun setInkTool(tool: InkTool) = _state.update { it.copy(activeTool = CanvasTool.INK, inkTool = tool, selectedElementId = null) }

    fun setShapeKind(kind: ShapeKind) = _state.update { it.copy(activeTool = CanvasTool.SHAPE, shapeKind = kind, selectedElementId = null) }

    fun setStrokeColor(color: String) = _state.update { it.copy(strokeColor = color) }

    fun setStrokeSize(size: StrokeSize) = _state.update { it.copy(strokeSize = size) }

    /** Turns a guide on or off, for this canvas and every other one. */
    fun setGuide(
        guide: CanvasGuide,
        isOn: Boolean,
    ) {
        val guides = if (isOn) _state.value.guides + guide else _state.value.guides - guide
        _state.update { it.copy(guides = guides) }
        viewModelScope.launch { guideSettings.set(guides) }
    }

    // --- Format, size and slides ---

    /** Changes what the canvas is exported as. [content] is the area its items cover. */
    fun setFormat(
        format: CanvasFormat,
        content: CanvasArea?,
    ) = edit { copy(frame = frame.reformatted(format, content)) }

    /** Changes the proportions, or makes a postcard free again when [size] is null. */
    fun setSize(
        size: CanvasSize?,
        content: CanvasArea?,
    ) = edit { copy(frame = frame.resized(size, content)) }

    /** Sets the frame while its edges are dragged. Call [beginGesture] once at the start of the drag. */
    fun dragFrame(
        width: Float,
        height: Float,
    ) = change { copy(frame = frame.withDimensions(width, height)) }

    fun showSlide(index: Int) {
        _state.update { it.copy(slide = index.coerceIn(0, it.document.frame.imageCount - 1)) }
    }

    /** Adds an empty slide in front of the slide at [index], or at the end, and shows it. */
    fun addSlide(
        measure: ElementMeasure,
        index: Int = _state.value.document.frame.imageCount,
    ) {
        edit { withSlideAfter(index - 1, measure) }
        showSlide(index)
    }

    fun removeSlide(
        index: Int,
        measure: ElementMeasure,
    ) = edit { withoutSlide(index, measure) }

    fun moveSlide(
        from: Int,
        to: Int,
        measure: ElementMeasure,
    ) {
        edit { withSlideMoved(from, to, measure) }
        showSlide(to)
    }

    /** Lays the photos out from scratch. Words, drawings and stickers stay where they are. */
    fun arrangeAgain() {
        viewModelScope.launch {
            val arrangement = arranger.again(_state.value.document)
            edit {
                val others = elements.filterNot { it is CanvasElement.Photo }.sortedBy { it.zIndex }
                val above = others.mapIndexed { index, element -> element.withZIndex(arrangement.elements.size + index) }
                copy(frame = arrangement.frame, elements = arrangement.elements + above)
            }
        }
    }

    // --- Undo ---

    fun undo() = show(history.undo(_state.value.document))

    fun redo() = show(history.redo(_state.value.document))

    private fun show(document: PostcardDocument?) {
        _state.update { it.withDocument(document ?: return).copy(steps = it.steps + 1) }
        publishHistory()
    }

    private fun pushUndo() {
        history.record(_state.value.document)
        publishHistory()
    }

    private fun publishHistory() = _state.update { it.copy(canUndo = canUndo, canRedo = canRedo) }

    // --- Saving ---

    private fun saveAfterChanges() {
        state
            .map { it.document }
            .distinctUntilChanged()
            .drop(1)
            .debounce(SAVE_DELAY_MS)
            .onEach { save() }
            .launchIn(viewModelScope)
    }

    /** Saves now, for when the app is about to leave the screen. */
    fun saveNow() {
        viewModelScope.launch { save() }
    }

    /** Saves, then runs [onClosed]. If saving fails the editor stays open so nothing is lost. */
    fun close(onClosed: () -> Unit) {
        viewModelScope.launch { if (save()) onClosed() }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    fun setTitle(title: String) = change { copy(title = title) }

    fun setCaption(caption: String) = change { copy(caption = caption) }

    /** Returns false only when the work could not be stored. A canvas nobody put anything on is not kept. */
    private suspend fun save(): Boolean {
        val result = saver.save(_state::value) { _state.update { it.copy(isSaved = true) } }
        if (result == CanvasSaver.Result.FAILED) _state.update { it.copy(notice = EditorNotice.SaveFailed) }
        return result != CanvasSaver.Result.FAILED
    }

    // --- Helpers ---

    /**
     * Makes one undoable change. A change that leaves the document as it was is not recorded. [isStep] is false when
     * what is added already shows, such as a stroke that was just drawn.
     */
    private fun edit(
        isStep: Boolean = true,
        transform: PostcardDocument.() -> PostcardDocument,
    ) {
        if (_state.value.load != CanvasLoad.Ready || _state.value.document.transform() == _state.value.document) return
        pushUndo()
        change(isStep, transform)
    }

    /** Makes one of many small changes that undo together, until [endContinuousEdit]. */
    private fun editContinuously(transform: PostcardDocument.() -> PostcardDocument) {
        if (!_state.value.isReady || _state.value.document.transform() == _state.value.document) return
        if (!isEditingContinuously) pushUndo()
        isEditingContinuously = true
        change(transform = transform)
    }

    /** Ends a row of small changes, such as one drag of a slider. */
    fun endContinuousEdit() {
        isEditingContinuously = false
    }

    private fun change(
        isStep: Boolean = false,
        transform: PostcardDocument.() -> PostcardDocument,
    ) {
        _state.update { it.withDocument(it.document.transform()).copy(steps = if (isStep) it.steps + 1 else it.steps) }
    }

    private fun add(create: (zIndex: Int) -> CanvasElement) {
        val element = create(_state.value.document.nextZIndex)
        edit { copy(elements = elements + element) }
        selectElement(element.id)
    }

    private fun changeTransform(
        elementId: Uuid,
        transform: (ElementTransform) -> ElementTransform,
    ) = change { copy(elements = elements.map { if (it.id == elementId) it.withTransform(transform(it.transform)) else it }) }

    private companion object {
        const val SAVE_DELAY_MS = 800L
    }
}
