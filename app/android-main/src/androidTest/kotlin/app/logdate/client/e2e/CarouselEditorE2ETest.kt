package app.logdate.client.e2e

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.navigation.TimelineDetailRoute
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Touches every button of the carousel and postcard editor on Android and looks for what each one did in the
 * canvas that was saved. A button that does nothing is noted and the rest are still tried, so one run names
 * everything that is broken.
 */
@RunWith(AndroidJUnit4::class)
class CarouselEditorE2ETest : CanvasOnAndroid() {
    private val broken = mutableListOf<String>()

    @Test
    fun photosAreAddedChangedAndRemoved() =
        buttons(CanvasFormat.CAROUSEL) { canvas ->
            step("Add opens the photos and a photo goes on the canvas") {
                val before = canvas.settled().elements.size
                tool("Add")
                tap(shelfPhoto("Teal hills"))
                canvas.becomes { it.elements.size == before + 1 }
            }
            step("Words from the day go on the canvas") {
                tap(hasText(WORDS) and !onCanvas)
                canvas.becomes { it.words(WORDS) }
            }
            step("Close puts the photos away") {
                tap(hasContentDescription("Close"))
                waitGone(hasText("All photos"))
            }
            step("Done lets go of what is selected") { letGo() }
            step("A small slide goes to that slide") { goToSlide(2) }
            step("Framed takes the frame off") {
                pick("Orange hills")
                val before = canvas.photo("Orange hills").presentation
                action("Framed")
                canvas.becomes { it.photo("Orange hills").presentation != before }
            }
            step("Caption writes under the photo") {
                action("Caption")
                write("Up the hill")
                tap(hasText("Done"))
                canvas.becomes { it.photo("Orange hills").caption == "Up the hill" }
            }
            step("To front lifts the photo") {
                action("To front")
                canvas.becomes { document -> document.photo("Orange hills").zIndex == document.elements.maxOf { it.zIndex } }
            }
            step("Replace swaps the picture") {
                val before = canvas.photo("Orange hills").mediaUri
                action("Replace")
                tap(shelfPhoto("Purple hills"))
                canvas.becomes { document -> document.elements.none { it is CanvasElement.Photo && it.mediaUri == before } }
            }
            step("Remove takes the photo away") {
                val before = canvas.settled().elements.size
                action("Remove")
                canvas.becomes { it.elements.size == before - 1 }
            }
            step("Undo and Redo") {
                val before = canvas.settled().elements.size
                tap(hasContentDescription("Undo"))
                canvas.becomes { it.elements.size == before + 1 }
                tap(hasContentDescription("Redo"))
                canvas.becomes { it.elements.size == before }
            }
        }

    @Test
    fun wordsAndDrawingsGoOnTheCanvas() =
        buttons(CanvasFormat.CAROUSEL) { canvas ->
            step("Text writes words") {
                tool("Text")
                write("Hello there")
                capture("text-with-keyboard")
                tap(hasText("Done"))
                canvas.becomes { it.words("Hello there") }
            }
            step("Edit changes words") {
                action("Edit")
                waitFor(hasSetTextAction())
                compose.onNode(hasSetTextAction()).performTextReplacement("Goodbye")
                tap(hasText("Done"))
                canvas.becomes { it.words("Goodbye") && !it.words("Hello there") }
            }
            step("Done lets go of the words") { letGo() }
            step("Draw draws a line") {
                tool("Draw")
                drag(y = 0.35f)
                canvas.becomes { it.lines().isNotEmpty() }
            }
            listOf("Highlighter", "Rectangle", "Circle", "Line", "Arrow").forEachIndexed { index, name ->
                step("$name draws") {
                    val before = canvas.settled().elements.size
                    tap((hasText(name) or hasContentDescription(name)) and !onCanvas)
                    drag(y = 0.25f + index * 0.03f)
                    canvas.becomes { it.elements.size == before + 1 }
                }
            }
            step("Thickness and color change the next line") {
                val before = canvas.settled().lines().first()
                tap(hasText("Pen"))
                tap(hasContentDescription("Thick"))
                tap(hasContentDescription("Color 3"))
                drag(y = 0.45f)
                canvas.becomes { document -> document.lines().any { it.color != before.color && it.strokeWidth > before.strokeWidth } }
            }
            step("Eraser takes a line away") {
                val before = canvas.settled().elements.size
                tap(hasText("Eraser"))
                drag(y = 0.45f)
                canvas.becomes { it.elements.size < before }
            }
            step("Done puts the pens away") {
                tap(hasText("Done"))
                waitGone(hasText("Highlighter"))
            }
        }

    @Test
    fun slidesAreAddedMovedAndRemoved() =
        buttons(CanvasFormat.CAROUSEL) { canvas ->
            step("The plus on the canvas adds a slide") {
                val before = canvas.settled().frame.slideCount
                tap(hasContentDescription("Add slide before slide 2"))
                canvas.becomes { it.frame.slideCount == before + 1 }
            }
            step("The plus at the end of the strip adds a slide") {
                val before = canvas.settled().frame.slideCount
                tap(hasContentDescription("Add slide"))
                canvas.becomes { it.frame.slideCount == before + 1 }
            }
            step("A small slide goes to that slide") { goToSlide(3) }
            step("Slides moves a slide right and left") {
                val before = canvas.settled().places()
                tool("Slides")
                tap(hasText("Move right"))
                canvas.becomes { it.places() != before }
                tap(hasText("Move left"))
                canvas.becomes { it.places() == before }
            }
            step("Remove takes the slide away") {
                val before = canvas.settled().frame.slideCount
                tap(hasText("Remove"))
                canvas.becomes { it.frame.slideCount == before - 1 }
            }
            step("Arrange lays the photos out again") {
                val before = canvas.settled()
                tap(hasText("Arrange"))
                canvas.becomes { it.places() != before.places() || it.frame != before.frame }
            }
        }

    @Test
    fun theBackgroundAndTheSizeChange() =
        buttons(CanvasFormat.CAROUSEL) { canvas ->
            step("Background takes a color") {
                val before = canvas.settled().background
                tool("Background")
                tap(hasContentDescription("Color 4") and isNotSelected())
                canvas.becomes { it.background != before && it.background is CanvasBackground.SolidColor }
            }
            step("Background takes a color from the photos") {
                val before = canvas.settled().background
                tap(hasContentDescription("Photo color 2"))
                canvas.becomes { it.background != before && it.background is CanvasBackground.SolidColor }
            }
            step("Mix a color opens the sliders") {
                tap(hasText("Mix a color"))
                waitFor(hasText("Brightness") or hasContentDescription("Brightness"))
            }
            step("Background takes a photo") {
                tap(hasText("Photo"))
                tap(shelfPhoto("Teal hills"))
                canvas.becomes { it.background is CanvasBackground.Photo }
            }
            step("Across slides stretches the photo") {
                tap(hasText("Across slides"))
                canvas.becomes { (it.background as? CanvasBackground.Photo)?.spread == PhotoSpread.ACROSS }
            }
            step("Draw draws on the background and Clear drawing clears it") {
                tap(hasText("Draw"))
                drag(y = 0.3f)
                canvas.becomes { it.backgroundDrawing.isNotEmpty() }
                tap(hasText("Clear drawing"))
                canvas.becomes { it.backgroundDrawing.isEmpty() }
                tap(hasText("Done"))
            }
            step("The size button changes the size") {
                tap(hasContentDescription("Change format and size"))
                tap(hasText("1:1"))
                canvas.becomes { it.frame.size == CanvasSize.SQUARE }
            }
            step("Guides turn on and off") {
                tap(hasText("Grid") and isNotSelected())
                waitFor(hasText("Grid") and isSelected())
                tap(hasText("Grid"))
                waitFor(hasText("Grid") and isNotSelected())
            }
            step("Custom takes other numbers") {
                tap(hasText("Custom"))
                compose.onNode(hasSetTextAction() and hasText("Width")).performTextReplacement("2")
                compose.onNode(hasSetTextAction() and hasText("Height")).performTextReplacement("3")
                canvas.becomes { it.frame.size == CanvasSize(2, 3) }
            }
            step("A name is kept") {
                compose.onNode(hasSetTextAction() and hasText("Name")).performTextInput("Hills")
                canvas.becomes { it.title == "Hills" }
            }
            step("Postcard makes it a postcard") {
                tap(hasText("Postcard"))
                canvas.becomes { it.frame.format == CanvasFormat.POSTCARD }
                tap(hasText("Done"))
            }
            step("Arrange lays out a postcard") {
                val before = canvas.settled().places()
                tool("Arrange")
                canvas.becomes { it.places() != before }
            }
        }

    @Test
    fun fingersMoveAndResizeAndTheWorkIsKept() =
        buttons(CanvasFormat.POSTCARD) { canvas ->
            step("Dragging moves a photo") {
                pick("Orange hills")
                val before = canvas.photo("Orange hills").transform
                val from = middleOf(photo("Orange hills"))
                device.swipe(from.x.roundToInt(), from.y.roundToInt(), from.x.roundToInt() + 200, from.y.roundToInt() + 120, SWIPE_STEPS)
                canvas.becomes { document ->
                    val after = document.photo("Orange hills").transform
                    abs(after.x - before.x) > 10 && abs(after.y - before.y) > 5
                }
            }
            step("Two fingers resize a photo") {
                val before = canvas.photo("Orange hills").transform.scaleX
                compose.onNode(photo("Orange hills")).performTouchInput {
                    down(0, center - Offset(40f, 0f))
                    down(1, center + Offset(40f, 0f))
                    repeat(8) {
                        updatePointerBy(0, Offset(-12f, 0f))
                        updatePointerBy(1, Offset(12f, 0f))
                        move()
                    }
                    up(0)
                    up(1)
                }
                canvas.becomes { it.photo("Orange hills").transform.scaleX > before }
            }
            step("Preview opens and Back closes it") {
                letGo()
                tap(hasContentDescription("Preview"))
                waitGone(hasContentDescription("Undo"))
                waitForStillScreen()
                capture("preview")
                device.pressBack()
                waitFor(hasContentDescription("Undo"))
            }
            step("Back leaves the editor and keeps the work") {
                val before = canvas.settled().places()
                tap(hasContentDescription("Back"))
                compose.waitUntil("the editor closes", WAIT) { current !is PostcardEditorRoute }
                assertEquals(before, canvas.settled().places())
            }
        }

    @Test
    fun aFinishedCarouselIsSharedChangedAndDeleted() =
        buttons(CanvasFormat.CAROUSEL) { canvas ->
            canvas.settled()
            open(PostcardViewerRoute(canvas))
            compose.waitUntil("the finished carousel opens", WAIT) { current == PostcardViewerRoute(canvas) }
            waitFor(hasContentDescription("Delete") and isEnabled())
            step("Preview shows only the slides") {
                tap(hasContentDescription("Preview"))
                waitGone(hasContentDescription("Delete"))
                device.pressBack()
                waitFor(hasContentDescription("Delete"))
            }
            step("Share keeps a caption") {
                tap(hasContentDescription("Share"))
                waitFor(hasText("Save to photos"))
                write("From the hills")
                tap(hasContentDescription("Back"))
                canvas.becomes { it.caption == "From the hills" }
            }
            step("Edit opens the editor and Back returns") {
                tap(hasContentDescription("Edit"))
                waitFor(hasContentDescription("Undo"))
                tap(hasContentDescription("Back"))
                waitFor(hasContentDescription("Delete"))
            }
            step("Delete deletes it") {
                tap(hasContentDescription("Delete"))
                tap(hasText("Delete"))
                compose.waitUntil("it is deleted", STEP) { saved(canvas) == null }
            }
        }

    @Test
    fun everyWayInOpensTheEditor() {
        withPhotos { today ->
            step("A day offers a carousel") {
                open(TimelineDetailRoute(today.toString()))
                tap(hasContentDescription("Make a carousel"))
                opensWithPhotos()
                device.pressBack()
            }
            step("The Library starts an empty postcard, and photos can be added") {
                tap(hasText("Library") or hasContentDescription("Library"))
                tap(hasText("New postcard"))
                tap(hasText("Add photos"))
                tap(hasText("All photos"))
                waitFor(anyShelfPhoto)
                capture("new-postcard-photos")
                compose.onAllNodes(anyShelfPhoto).onFirst().fetchSemanticsNode().boundsInWindow.center.let {
                    device.click(it.x.roundToInt(), it.y.roundToInt())
                }
                waitFor(onCanvas)
                leaveEditor()
            }
            listOf("Postcard", "Carousel").forEach { format ->
                step("Photos picked in the Library become a $format") {
                    val inLibrary = hasContentDescription("Photo from", substring = true)
                    waitFor(inLibrary)
                    compose.onAllNodes(inLibrary).onFirst().performTouchInput { longClick() }
                    tapInBar(format)
                    opensWithPhotos()
                }
            }
        }
        assertNothingBroken()
    }

    // --- Ways in ---

    private fun opensWithPhotos() {
        compose.waitUntil("the editor opens", WAIT) { current is PostcardEditorRoute }
        waitFor(onCanvas and hasContentDescription("Photo", substring = true))
        waitFor(hasContentDescription("Preview") and isEnabled())
        leaveEditor()
    }

    private fun leaveEditor() {
        repeat(4) {
            if (current !is PostcardEditorRoute) return
            device.pressBack()
            compose.waitForIdle()
            Thread.sleep(SAVE_TIME)
        }
        assertTrue(current !is PostcardEditorRoute, "Back doesn't leave the editor")
    }

    /** The bar's last actions are in its menu on a narrow phone. */
    private fun tapInBar(name: String) {
        val button = (hasText(name) or hasContentDescription(name)) and hasClickAction() and isEnabled()
        waitFor(button or hasContentDescription("More"))
        if (!isShown(button)) tap(hasContentDescription("More"))
        tap(button)
    }

    // --- Steps ---

    private fun buttons(
        format: CanvasFormat,
        check: (canvas: Uuid) -> Unit,
    ) {
        editing(format) { canvas ->
            waitFor(hasContentDescription("Preview") and isEnabled())
            waitForStillScreen()
            check(canvas)
        }
        assertNothingBroken()
    }

    /** Tries [what] and carries on when it doesn't work. */
    private fun step(
        what: String,
        attempt: () -> Unit,
    ) {
        try {
            attempt()
        } catch (problem: Throwable) {
            broken += "$what: ${problem.message?.lineSequence()?.first()}"
            capture("broken-${broken.size}-${what.lowercase().replace(Regex("[^a-z0-9]+"), "-")}")
        }
    }

    private fun assertNothingBroken() = assertTrue(broken.isEmpty(), broken.joinToString("\n", prefix = "Broken on Android:\n"))

    private fun tool(name: String) = tap(hasContentDescription(name) and !onCanvas)

    /** One of the actions for what is selected, which are in the More menu when they don't fit. */
    private fun action(name: String) {
        waitFor(hasContentDescription("Done"))
        if (isShown(hasContentDescription(name) and hasClickAction() and !onCanvas)) {
            tool(name)
        } else {
            tap(hasContentDescription("More"))
            tap(hasText(name))
        }
    }

    private fun pick(name: String) {
        tap(photo(name))
        waitFor(photo(name) and isSelected())
    }

    /** Only a slide whose picture shows in the strip can be tapped. */
    private fun goToSlide(number: Int) {
        val slide = hasContentDescription("Slide $number of", substring = true)
        tap(slide)
        waitFor(slide and isSelected())
    }

    private fun letGo() {
        if (isShown(onCanvas and isSelected())) tap(hasContentDescription("Done"))
        waitFor(hasContentDescription("Background"))
    }

    private fun write(words: String) {
        waitFor(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput(words)
    }

    /** Draws with a finger across the middle of the window, [y] of the way down. */
    private fun drag(y: Float) {
        val height = (device.displayHeight * y).roundToInt()
        device.swipe(device.displayWidth * 3 / 10, height, device.displayWidth * 6 / 10, height, SWIPE_STEPS)
        compose.waitForIdle()
    }

    private fun waitGone(match: SemanticsMatcher) = compose.waitUntil("${match.description} goes away", STEP) { !isShown(match) }

    private val onCanvas = SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and hasClickAction()
    private val anyShelfPhoto =
        hasContentDescription("Photo", substring = true) and hasClickAction() and !onCanvas and
            SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)

    private fun photo(name: String) = hasContentDescription(name, substring = true) and onCanvas

    private fun shelfPhoto(name: String) = hasContentDescription(name, substring = true) and hasClickAction() and !onCanvas

    // --- What was saved ---

    /** The canvas once everything done so far is saved. */
    private fun Uuid.settled(): PostcardDocument {
        Thread.sleep(SAVE_TIME)
        compose.waitUntil("the canvas is saved", STEP) { saved(this) != null }
        return checkNotNull(saved(this))
    }

    private fun Uuid.photo(name: String): CanvasElement.Photo = settled().photo(name)

    private fun Uuid.becomes(check: (PostcardDocument) -> Boolean) =
        compose.waitUntil("the saved canvas shows it", STEP) { saved(this)?.let(check) == true }

    private fun PostcardDocument.photo(name: String) = elements.filterIsInstance<CanvasElement.Photo>().first { it.altText == name }

    private fun PostcardDocument.words(content: String) = elements.any { it is CanvasElement.Text && it.content == content }

    private fun PostcardDocument.lines() = elements.filterIsInstance<CanvasElement.Ink>()

    private fun PostcardDocument.places() = elements.associate { it.id to (it.transform.x.roundToInt() to it.transform.y.roundToInt()) }

    private companion object {
        /** Longer than the editor waits before it saves. */
        const val SAVE_TIME = 1_500L
        const val STEP = 10_000L
        const val SWIPE_STEPS = 25
    }
}
