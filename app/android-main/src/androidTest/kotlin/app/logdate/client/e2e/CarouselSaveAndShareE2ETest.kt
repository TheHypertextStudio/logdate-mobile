package app.logdate.client.e2e

import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.graphics.toColorInt
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.feature.core.GlobalAppUiLoadedState
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.navigation.LogDateNavDisplay
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Makes a carousel from a day's photos, saves it to the phone's photo library, and hands it to Android's share sheet. */
@RunWith(AndroidJUnit4::class)
class CarouselSaveAndShareE2ETest {
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain =
        RuleChain
            .outerRule(HangEvidenceTimeout(minutes = 8))
            .around(compose)
            .around(ComposeFailureEvidenceRule(compose))
    private var pending by mutableStateOf<NavKey?>(null)
    private var current by mutableStateOf<NavKey?>(null)
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun aCarouselMadeFromADayIsSavedToPhotosAndShared() =
        editing(CanvasFormat.CAROUSEL) { canvas ->
            openSharing("carousel")
            tap(hasText("Save to photos"))
            waitFor(hasText("Saved"))
            capture("carousel-saved")
            val saved = savedImages(canvas)
            assertTrue(saved.isNotEmpty(), "No finished image reached the photo library")
            saved.forEach(::assertReadyForInstagram)

            tap(hasText("Share"))
            compose.waitUntil(WAIT) { device.currentPackageName != context.packageName }
            waitForStillScreen()
            capture("carousel-share-sheet")
            device.pressBack()
        }

    @Test
    fun aPostcardIsSharedOnAnUprightPhone() = editing(CanvasFormat.POSTCARD) { captureSharing("postcard") }

    @Test
    fun aPostcardIsSharedOnAPhoneHeldSideways() = sideways { editing(CanvasFormat.POSTCARD) { captureSharing("sideways-postcard") } }

    @Test
    fun aCarouselIsSharedOnAPhoneHeldSideways() = sideways { editing(CanvasFormat.CAROUSEL) { captureSharing("sideways-carousel") } }

    /** Photographs the editor and then the share screen, whose buttons all have to stay clear of the system's own parts. */
    private fun captureSharing(name: String) {
        openSharing(name)
        val window = compose.activity.window.decorView
        val covered =
            window.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        listOf(hasContentDescription("Back"), hasText("Share"), hasText("Save to photos")).forEach { button ->
            val bounds = compose.onNode(button and hasClickAction()).fetchSemanticsNode().boundsInWindow
            val isClear =
                bounds.left >= covered.left &&
                    bounds.top >= covered.top &&
                    bounds.right <= window.width - covered.right &&
                    bounds.bottom <= window.height - covered.bottom
            assertTrue(isClear, "${button.description} at $bounds is under the system's $covered")
        }
    }

    /** Photographs the editor and then the share screen it opens. */
    private fun openSharing(name: String) {
        val share = hasText("Share") or hasContentDescription("Share")
        waitFor(share and hasClickAction() and isEnabled())
        waitForStillScreen()
        capture("$name-editor")
        tap(share)
        waitFor(hasText("Save to photos") and isEnabled())
        waitForStillScreen()
        capture("$name-share")
    }

    /** Opens a new canvas made from today's photos, with mailing on so every way to share shows. Leaves nothing behind. */
    private fun editing(
        format: CanvasFormat,
        check: (canvas: Uuid) -> Unit,
    ): Unit =
        runBlocking {
            require(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
            val notes = GlobalContext.get().get<JournalNotesRepository>()
            val flags = GlobalContext.get().get<FeatureFlagStore>()
            val couldPrint = flags.isEnabled(FeatureFlag.PRINTING)
            val indexed =
                GlobalContext
                    .get()
                    .get<IndexedMediaRepository>()
                    .observeAllMedia()
                    .first()
                    .mapTo(mutableSetOf()) { it.uid }
            val now = Clock.System.now()
            val day = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val photos = listOf("#F2A65A", "#7FB7BE", "#B8A1D9").map(::photoWithLocation)
            val entries =
                photos.map { photo ->
                    JournalNote.Image(creationTimestamp = now, lastUpdated = now, mediaRef = Uri.fromFile(photo).toString())
                }
            val canvas = Uuid.random()
            try {
                flags.setEnabled(FeatureFlag.PRINTING, true)
                entries.forEach { notes.create(it) }
                showApp()
                compose.waitUntil(WAIT) { current == HomeRoute }
                compose.runOnIdle { pending = PostcardEditorRoute(canvas.toString(), CanvasStart.Day(day, format)) }
                check(canvas)
            } finally {
                flags.setEnabled(FeatureFlag.PRINTING, couldPrint)
                savedImages(canvas).forEach { context.contentResolver.delete(it, null, null) }
                entries.forEach { notes.removeById(it.uid) }
                // Deleting an entry keeps its photo in the Library's index, and the next test's day would show it.
                val index = GlobalContext.get().get<IndexedMediaRepository>()
                index
                    .observeAllMedia()
                    .first()
                    .filterNot { it.uid in indexed }
                    .forEach { index.remove(it.uid) }
                photos.forEach(File::delete)
            }
        }

    /** Turns the phone on its side and gives it a camera cutout, which is then at the side of the window. */
    private fun sideways(check: () -> Unit) {
        val overlay = "com.android.internal.display.cutout.emulation.hole"
        assertTrue(overlay in device.executeShellCommand("cmd overlay list"), "The emulator can't show a camera cutout")
        try {
            device.executeShellCommand("cmd overlay enable-exclusive --category $overlay")
            compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(WAIT) {
                compose.activity.window.decorView
                    .run { width > height }
            }
            check()
        } finally {
            device.executeShellCommand("cmd overlay disable $overlay")
        }
    }

    /** A photo that knows where it was taken, so the test can tell when that leaks into a finished image. */
    private fun photoWithLocation(sky: String): File {
        val file = File(context.filesDir, "carousel-${Uuid.random()}.jpg")
        val picture = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).also { drawLandscape(Canvas(it), sky.toColorInt()) }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "36/1,10/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            saveAttributes()
        }
        checkNotNull(ExifInterface(file.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE)) { "The photo has no location to leak" }
        return file
    }

    /** Hills under an evening sky, so the screenshots show how a photo looks in the carousel and the share sheet. */
    private fun drawLandscape(
        canvas: Canvas,
        sky: Int,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 700f, sky, Color.WHITE, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        paint.shader = null
        paint.color = Color.WHITE
        canvas.drawCircle(820f, 380f, 70f, paint)
        paint.color = "#5B7B6F".toColorInt()
        canvas.drawOval(-300f, 480f, 900f, 1300f, paint)
        paint.color = "#33524A".toColorInt()
        canvas.drawOval(350f, 580f, 1700f, 1400f, paint)
    }

    /** Waits for photos and previews to finish loading, which is when the screen stops changing. */
    private fun waitForStillScreen() {
        val shot = File(context.cacheDir, "still.png")
        var before = ByteArray(0)
        repeat(STILL_CHECKS) {
            Thread.sleep(STILL_FOR)
            assertTrue(device.takeScreenshot(shot))
            val now = shot.readBytes()
            if (now.contentEquals(before)) return
            before = now
        }
    }

    private fun savedImages(canvas: Uuid): List<Uri> {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val rows = context.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID), name, arrayOf("logdate-$canvas-%"), null)
        return assertNotNull(rows).use {
            buildList { while (it.moveToNext()) add(ContentUris.withAppendedId(images, it.getLong(0))) }
        }
    }

    private fun assertReadyForInstagram(image: Uri) {
        val bytes = assertNotNull(context.contentResolver.openInputStream(image)).use { it.readBytes() }
        val picture = assertNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(1080 to 1350, picture.width to picture.height)
        assertNull(ExifInterface(bytes.inputStream()).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    }

    private fun waitFor(match: SemanticsMatcher) = compose.waitUntil(WAIT) { compose.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(label: SemanticsMatcher) {
        val button = label and hasClickAction() and isEnabled()
        compose.waitUntil(WAIT) { compose.onAllNodes(button).fetchSemanticsNodes().size == 1 }
        compose.onNode(button).performClick()
    }

    private fun showApp() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            LogDateTheme(dynamicColor = false) {
                LogDateNavDisplay(
                    appUiState = GlobalAppUiLoadedState(isLoaded = true, isOnboarded = true),
                    onShowUnlockPrompt = {},
                    pendingNavKey = pending,
                    onPendingNavKeyConsumed = { pending = null },
                    onCurrentNavKeyChanged = { current = it },
                )
            }
        }
    }

    private fun capture(name: String) {
        val output = requireNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
        assertTrue(device.takeScreenshot(File(output, "$name.png")))
    }

    private companion object {
        const val WAIT = 30_000L
        const val STILL_FOR = 700L
        const val STILL_CHECKS = 15
    }
}
