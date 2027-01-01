package app.logdate.benchmark.phone

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Makes a postcard in the shrunk build that Google Play gets, the way a person does: turns the
 * editor on in Labs, adds photos to the Library, and touches the editor's buttons. Shrinking can
 * break code that works in the debug build, which every other carousel test runs.
 *
 * It measures nothing. It lives here because this module is the only one that tests that build.
 * One run lists every button that is broken.
 */
@RunWith(AndroidJUnit4::class)
class CarouselInReleaseTest {
    @get:Rule
    val hiddenSystemDialogs = HiddenSystemDialogsRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val pictures = mutableListOf<Uri>()
    private val broken = mutableListOf<String>()

    @Before
    fun setUp() {
        device.setOrientationNatural()
        listOf(Color.rgb(235, 140, 60), Color.rgb(60, 140, 150)).forEach(::savePicture)
        device.executeShellCommand("pm grant $APP android.permission.READ_MEDIA_IMAGES")
        PhoneBenchmarkConfig.stopAppProcess(device)
    }

    @After
    fun tearDown() {
        pictures.forEach { instrumentation.context.contentResolver.delete(it, null, null) }
    }

    @Test
    fun everyButtonAnswersInTheBuildPeopleInstall() {
        runCatching(::turnTheEditorOn).onFailure { capture("broken-labs") }.getOrThrow()
        step("The Library takes photos") { addPhotosToTheLibrary() }
        backTo(By.text("New postcard"))
        fillThePostcard()
        turnItIntoACarouselAndShareIt()
        assertTrue(broken.joinToString("\n", prefix = "Broken in the release build:\n"), broken.isEmpty())
    }

    private fun fillThePostcard() {
        step("New postcard opens the editor") {
            tap(By.text("New postcard"))
            find(By.desc("Preview").enabled(true))
        }
        step("Add photos puts a photo on the canvas") {
            tap(By.text("Add photos"))
            tap(By.text("All photos"))
            tap(By.desc(Pattern.compile("Photo, .*")))
            find(By.desc("Undo").enabled(true))
            tap(By.desc("Close"))
        }
        step("Done lets go of the photo") { letGo() }
        step("Text writes words") {
            tap(By.desc("Text"))
            find(By.clazz("android.widget.EditText")).text = "Hello there"
            tap(By.text("Done"))
            find(By.desc("Hello there"))
            letGo()
        }
        step("Undo takes the words away and Redo brings them back") {
            tap(By.desc("Undo").enabled(true))
            gone(By.desc("Hello there"))
            tap(By.desc("Redo").enabled(true))
            find(By.desc("Hello there"))
        }
        step("Draw draws a line") {
            tap(By.desc("Draw"))
            val y = device.displayHeight * 3 / 10
            device.swipe(device.displayWidth * 3 / 10, y, device.displayWidth * 6 / 10, y, SWIPE_STEPS)
            tap(By.text("Done"))
            find(By.desc("Drawing"))
            letGo()
        }
        step("Background takes a color") {
            tap(By.desc("Background"))
            tap(By.desc("Color 4"))
            find(By.checked(true).hasDescendant(By.desc("Color 4")))
            tap(By.text("Done"))
        }
    }

    private fun turnItIntoACarouselAndShareIt() {
        step("Format and size makes it a carousel") {
            tap(By.desc("Change format and size"))
            tap(By.text("Carousel"))
            tap(By.text("Done"))
            find(By.desc("Slides"))
        }
        step("The plus adds a slide") {
            tap(By.desc("Add slide"))
            find(By.desc(Pattern.compile("Slide 2 of.*")))
        }
        step("Preview shows only the slides") {
            tap(By.desc("Preview"))
            gone(By.desc("Undo"))
            device.pressBack()
            find(By.desc("Undo"))
        }
        step("Share saves the images") {
            tap(By.desc("Share"))
            tap(By.text("Save to photos"))
            find(By.text("Saved"), SLOW)
            tap(By.desc("Back"))
            find(By.desc("Undo"))
        }
        step("Back keeps it in the Library, and it opens again") {
            tap(By.desc("Back"))
            tap(By.desc(Pattern.compile("Carousel from.*")))
            tap(By.desc("Edit"))
            find(By.desc("Hello there"))
        }
    }

    // --- Getting to the editor ---

    private fun turnTheEditorOn() {
        launch(
            Intent(Intent.ACTION_MAIN)
                .setClassName(APP, "app.logdate.client.MainActivity")
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .putExtra("app.logdate.client.testing.onboarding.FIXTURE", PhoneBenchmarkConfig.onboardedHomeFixtureJson()),
        )
        find(By.text("Search your memories"), SLOW)
        launch(Intent(Intent.ACTION_VIEW, Uri.parse("logdate://settings")).setPackage(APP))
        scrollTo(By.text("About LogDate")).click()
        // Labs keeps most switches for people who turned developer mode on this way.
        repeat(TAPS_FOR_DEVELOPER_MODE) { tap(By.textStartsWith("App version:")) }
        find(By.text("Hide developer mode"))
        tap(By.text("Labs"))
        scrollTo(By.text("Postcards and carousels")).click()
        find(By.checked(true))
        capture("labs")
        backTo(By.text("Library"))
        tap(By.text("Library"))
    }

    private fun backTo(place: BySelector) {
        repeat(MOST_SCREENS_BACK) {
            if (device.wait(Until.hasObject(place), SHORT)) return
            device.pressBack()
        }
        find(place)
    }

    private fun addPhotosToTheLibrary() {
        tap(By.text("Add photos"))
        val inPicker = By.desc(Pattern.compile("(Photo|Media|Image).*(taken|item|selected).*"))
        find(By.pkg(Pattern.compile(".*(photopicker|providers.media).*")), SLOW)
        find(inPicker, SLOW)
        device.findObjects(inPicker).take(pictures.size).forEach { it.click() }
        tap(By.text(Pattern.compile("(Add|Done).*")))
        find(By.desc(Pattern.compile("Photo from.*")), SLOW)
        capture("library")
    }

    private fun launch(intent: Intent) {
        instrumentation.context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun savePicture(sky: Int) {
        val picture = Bitmap.createBitmap(PICTURE_WIDTH, PICTURE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(sky)
        val hill = Paint().apply { color = Color.rgb(50, 80, 70) }
        canvas.drawCircle(PICTURE_WIDTH / 2f, PICTURE_HEIGHT * 1.6f, PICTURE_HEIGHT.toFloat(), hill)
        val resolver = instrumentation.context.contentResolver
        val details =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "carousel-test-$sky.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            }
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details))
        pictures += uri
        checkNotNull(resolver.openOutputStream(uri)).use { picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }

    // --- Steps ---

    /** Tries [what] and carries on when it doesn't work. */
    private fun step(
        what: String,
        attempt: () -> Unit,
    ) {
        val name = what.lowercase().replace(Regex("[^a-z0-9]+"), "-")
        runCatching(attempt)
            .onSuccess { capture(name) }
            .onFailure {
                broken += "$what: ${it.message ?: it}"
                capture("broken-$name")
            }
    }

    private fun letGo() {
        if (!device.wait(Until.hasObject(By.desc("Background")), SHORT)) tap(By.desc("Done"))
        find(By.desc("Background"))
    }

    /**
     * Taps a button once it can be used and has stopped moving. Panels grow into place, and a tap where a button was a
     * moment ago misses it.
     */
    private fun tap(button: BySelector) {
        find(button)
        val end = System.currentTimeMillis() + WAIT
        var before: Rect? = null
        while (System.currentTimeMillis() < end) {
            val now = device.findObject(button)?.let(::restingPlace)
            if (now != null && now == before) break
            before = now
            SystemClock.sleep(STILL)
        }
        find(button).click()
        device.waitForIdle()
    }

    /** Where [button] is, or null while it is off or being replaced. Its words can be a part of their own on it. */
    private fun restingPlace(button: UiObject2): Rect? =
        try {
            button.visibleBounds.takeIf { button.isEnabled && button.parent?.isEnabled != false }
        } catch (_: StaleObjectException) {
            null
        }

    private fun find(
        what: BySelector,
        timeout: Long = WAIT,
    ): UiObject2 = checkNotNull(look(what, timeout)) { "$what doesn't show" }

    /** Answers the emulator's own "isn't responding" dialogs while it waits, because they cover LogDate. */
    private fun look(
        what: BySelector,
        timeout: Long,
    ): UiObject2? {
        val end = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < end) {
            device.wait(Until.findObject(what), SHORT)?.let { return it }
            PhoneBenchmarkConfig.dismissEmulatorSystemDialog(device)
        }
        return null
    }

    private fun gone(what: BySelector) = check(device.wait(Until.gone(what), WAIT)) { "$what still shows" }

    /** A list that fits on the screen doesn't scroll, so this looks before it scrolls. */
    private fun scrollTo(what: BySelector): UiObject2 {
        look(what, WAIT)?.let { return it }
        val list = find(By.scrollable(true))
        return checkNotNull(list.scrollUntil(Direction.DOWN, Until.findObject(what))) { "$what isn't in the list" }
    }

    private fun capture(name: String) = PhoneBenchmarkConfig.saveScreenEvidence(device, "carousel-$name")

    private companion object {
        const val APP = PhoneBenchmarkConfig.PACKAGE_NAME
        const val STILL = 250L
        const val SHORT = 2_000L
        const val WAIT = 15_000L
        const val SLOW = 60_000L
        const val SWIPE_STEPS = 25
        const val TAPS_FOR_DEVELOPER_MODE = 7
        const val MOST_SCREENS_BACK = 5
        const val PICTURE_WIDTH = 1200
        const val PICTURE_HEIGHT = 900
        const val JPEG_QUALITY = 90
    }
}
