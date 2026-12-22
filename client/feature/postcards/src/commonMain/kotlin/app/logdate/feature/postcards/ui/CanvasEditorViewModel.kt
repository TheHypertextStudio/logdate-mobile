package app.logdate.feature.postcards.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.memories.readDocument
import app.logdate.feature.postcards.memories.toPostcard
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
import app.logdate.feature.postcards.model.reformatted
import app.logdate.feature.postcards.model.resized
import app.logdate.feature.postcards.model.withDimensions
import app.logdate.feature.postcards.model.withPresentation
import app.logdate.feature.postcards.model.withSlideAfter
import app.logdate.feature.postcards.model.withSlideMoved
import app.logdate.feature.postcards.model.withTransform
import app.logdate.feature.postcards.model.withoutSlide
import app.logdate.shared.model.PhotoPresentation
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_untitled
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * Edits one canvas: what is on it, what it is exported as, and its undo history. Changes save by themselves.
 *
 * @param nameless The name stored for a canvas without a title.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class CanvasEditorViewModel(
    private val target: PostcardEditorTarget,
    private val postcardRepository: PostcardRepository,
    private val stickerRepository: StickerRepository,
    private val memories: CanvasMemories,
    private val guideSettings: CanvasGuideSettings,
    private val nameless: suspend () -> String = { getString(Res.string.postcards_untitled) },
) : ViewModel() {
    private val _state = MutableStateFlow(CanvasEditorState(document = newDocument(), load = CanvasLoad.Preparing))
    val state: StateFlow<CanvasEditorState> = _state.asStateFlow()

    private val history = CanvasHistory()
    private val saving = Mutex()
    private val arranger = CanvasArranger(memories)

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

    private fun newDocument(): PostcardDocument {
        val now = Clock.System.now()
        return PostcardDocument(
            id = target.postcardId ?: Uuid.random(),
            title = "",
            createdAt = now,
            modifiedAt = now,
            sourceMomentRef = target.sourceMomentRef,
            day = (target.start as? CanvasStart.Day)?.day,
            year = (target.start as? CanvasStart.Year)?.year,
            background = CanvasBackground.SolidColor(CanvasPalette.paper.first()),
        )
    }

    // --- Opening ---

    private suspend fun open() {
        val stored = target.postcardId?.let { postcardRepository.getPostcard(it) }
        if (stored != null) {
            val document = stored.readDocument()
            _state.update {
                if (document == null) {
                    it.copy(load = CanvasLoad.Unreadable)
                } else {
                    it.copy(document = document, load = CanvasLoad.Ready, isSaved = true)
                }
            }
            return
        }
        val arrangement =
            try {
                arranger.begin(target.start)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Could not lay out photos on a new canvas", e)
                null
            }
        _state.update { current ->
            if (arrangement == null) return@update current.copy(load = CanvasLoad.Ready)
            current.copy(
                document =
                    current.document.copy(
                        frame = arrangement.frame,
                        elements = arrangement.elements,
                        day = current.document.day ?: arrangement.onlyDay(),
                    ),
                load = CanvasLoad.Ready,
                notice = target.start.noticeAbout(arrangement),
            )
        }
    }

    private fun observeStickers() {
        stickerRepository
            .observeAllStickers()
            .onEach { stickers ->
                val items = stickers.map { StickerShelfItem(id = it.id, imageUri = it.imageUri, label = it.label) }
                val uris = stickers.associate { it.id to it.imageUri }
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
        changePhoto(
            elementId,
        ) { it.copy(mediaUri = photo.mediaUri, momentRef = photo.momentRef, altText = photo.altText, takenAt = photo.takenAt) }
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

    /** Adds a finished stroke or shape over everything else. */
    fun addDrawing(element: CanvasElement) = add(select = false) { zIndex -> element.withZIndex(zIndex) }

    fun addSticker(
        stickerRef: Uuid,
        centerX: Float,
        centerY: Float,
    ) = add { zIndex ->
        CanvasElement.Sticker(
            id = Uuid.random(),
            stickerRef = stickerRef,
            transform = ElementTransform(x = centerX - STICKER_HALF, y = centerY - STICKER_HALF),
            zIndex = zIndex,
        )
    }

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
            scaleX = (it.scaleX * scaleDelta).coerceIn(MIN_ELEMENT_SCALE, MAX_ELEMENT_SCALE),
            scaleY = (it.scaleY * scaleDelta).coerceIn(MIN_ELEMENT_SCALE, MAX_ELEMENT_SCALE),
            rotation = it.rotation + rotationDelta,
        )
    }

    fun setBackground(color: String) = edit { copy(background = CanvasBackground.SolidColor(color)) }

    fun setTextColor(
        elementId: Uuid,
        color: String,
    ) = edit { changeText(elementId) { it.copy(color = color) } }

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
    ) = add { zIndex ->
        CanvasElement.Text(
            id = Uuid.random(),
            content = content,
            fontFamily = fontFamily,
            color = color,
            fontSize = fontSize,
            transform = ElementTransform(x = centerX - CanvasElement.Text.DEFAULT_WIDTH / 2, y = centerY - fontSize),
            zIndex = zIndex,
        )
    }

    // --- Tools ---

    fun setActiveTool(tool: CanvasTool) {
        _state.update { it.copy(activeTool = tool, selectedElementId = if (tool == CanvasTool.SELECT) it.selectedElementId else null) }
    }

    fun setInkTool(tool: InkTool) = _state.update { it.copy(activeTool = CanvasTool.INK, inkTool = tool, selectedElementId = null) }

    fun setShapeKind(kind: ShapeKind) = _state.update { it.copy(activeTool = CanvasTool.SHAPE, shapeKind = kind, selectedElementId = null) }

    fun setStrokeColor(color: String) = _state.update { it.copy(strokeColor = color) }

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

    fun addSlide(measure: ElementMeasure) {
        val slide = _state.value.document.frame.imageCount - 1
        edit { withSlideAfter(slide, measure) }
        showSlide(slide + 1)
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
        if (document == null) return
        _state.update { current ->
            current.copy(
                document = document,
                selectedElementId = current.selectedElementId?.takeIf { id -> document.elements.any { it.id == id } },
                slide = current.slide.coerceAtMost(document.frame.imageCount - 1),
            )
        }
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

    /** Returns false only when the work could not be stored. A canvas nobody put anything on is not kept. */
    private suspend fun save(): Boolean =
        saving.withLock {
            val current = _state.value
            if (current.load != CanvasLoad.Ready) return true
            if (!current.isSaved && current.document.elements.isEmpty()) return true
            try {
                val postcard = current.document.toPostcard { nameless() }
                if (current.isSaved) postcardRepository.updatePostcard(postcard) else postcardRepository.createPostcard(postcard)
                _state.update { it.copy(isSaved = true) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Could not save the canvas", e)
                _state.update { it.copy(notice = EditorNotice.SaveFailed) }
                false
            }
        }

    // --- Helpers ---

    /** Makes one undoable change. A change that leaves the document as it was is not recorded. */
    private fun edit(transform: PostcardDocument.() -> PostcardDocument) {
        if (_state.value.load != CanvasLoad.Ready || _state.value.document.transform() == _state.value.document) return
        pushUndo()
        change(transform)
    }

    private fun change(transform: PostcardDocument.() -> PostcardDocument) {
        _state.update { current ->
            val document = current.document.transform()
            current.copy(document = document, slide = current.slide.coerceIn(0, document.frame.imageCount - 1))
        }
    }

    private fun add(
        select: Boolean = true,
        create: (zIndex: Int) -> CanvasElement,
    ) {
        val element =
            create(
                (
                    _state.value.document.elements
                        .maxOfOrNull { it.zIndex } ?: -1
                ) + 1,
            )
        edit { copy(elements = elements + element) }
        if (select) selectElement(element.id)
    }

    private fun changeTransform(
        elementId: Uuid,
        transform: (ElementTransform) -> ElementTransform,
    ) = change { copy(elements = elements.map { if (it.id == elementId) it.withTransform(transform(it.transform)) else it }) }

    private companion object {
        const val SAVE_DELAY_MS = 800L
        const val NEW_PHOTO_SHARE = 0.6f
        const val MIN_ELEMENT_SCALE = 0.1f
        const val MAX_ELEMENT_SCALE = 10f
        const val STICKER_HALF = 40f
    }
}

internal const val DEFAULT_TEXT_SIZE = 28f
