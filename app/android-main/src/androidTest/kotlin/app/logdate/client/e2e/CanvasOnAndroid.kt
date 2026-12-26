package app.logdate.client.e2e

import android.content.ContentUris
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.toColorInt
import androidx.navigation3.runtime.NavKey
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.core.GlobalAppUiLoadedState
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.navigation.LogDateNavDisplay
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Rule
import org.junit.rules.RuleChain
import org.koin.core.context.GlobalContext
import java.io.File
import kotlin.math.roundToInt
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The carousel and postcard editor in the app, with today's photos to work on and touches that go through Android itself. */
abstract class CanvasOnAndroid {
    protected val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain =
        RuleChain
            .outerRule(HangEvidenceTimeout(minutes = 8))
            .around(compose)
            .around(ComposeFailureEvidenceRule(compose))
    private var pending by mutableStateOf<NavKey?>(null)
    protected var current by mutableStateOf<NavKey?>(null)
        private set
    protected val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    protected val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /** Opens a new canvas made from today's photos, with mailing on so every way to share shows. Leaves nothing behind. */
    protected fun editing(
        format: CanvasFormat,
        check: (canvas: Uuid) -> Unit,
    ) = withPhotos { day ->
        val canvas = Uuid.random()
        try {
            open(PostcardEditorRoute(canvas.toString(), CanvasStart.Day(day, format)))
            check(canvas)
        } finally {
            savedImages(canvas).forEach { context.contentResolver.delete(it, null, null) }
        }
    }

    /** Starts the app on Home with three photos and some words from today. Removes them and every canvas made from them. */
    protected fun withPhotos(check: (today: LocalDate) -> Unit): Unit =
        runBlocking {
            require(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
            val notes = GlobalContext.get().get<JournalNotesRepository>()
            val flags = GlobalContext.get().get<FeatureFlagStore>()
            val index = GlobalContext.get().get<IndexedMediaRepository>()
            val canvases = GlobalContext.get().get<PostcardRepository>()
            val changed = listOf(FeatureFlag.PRINTING, FeatureFlag.CANVAS_EDITOR).associateWith { flags.isEnabled(it) }
            val indexed = index.observeAllMedia().first().mapTo(mutableSetOf()) { it.uid }
            val kept = canvases.observeAllPostcards().first().mapTo(mutableSetOf()) { it.id }
            val now = Clock.System.now()
            val photos = PHOTOS.values.map(::photoWithLocation)
            val entries =
                PHOTOS.keys.zip(photos) { name, photo ->
                    JournalNote.Image(creationTimestamp = now, lastUpdated = now, mediaRef = Uri.fromFile(photo).toString(), altText = name)
                } + JournalNote.Text(creationTimestamp = now, lastUpdated = now, content = WORDS)
            try {
                changed.keys.forEach { flags.setEnabled(it, true) }
                entries.forEach { notes.create(it) }
                showApp()
                compose.waitUntil(WAIT) { current == HomeRoute }
                check(now.toLocalDateTime(TimeZone.currentSystemDefault()).date)
            } finally {
                changed.forEach { (flag, wasOn) -> flags.setEnabled(flag, wasOn) }
                entries.forEach { notes.removeById(it.uid) }
                canvases
                    .observeAllPostcards()
                    .first()
                    .filterNot { it.id in kept }
                    .forEach { canvases.deletePostcard(it.id) }
                // Deleting an entry keeps its photo in the Library's index, and the next test's day would show it.
                index
                    .observeAllMedia()
                    .first()
                    .filterNot { it.uid in indexed }
                    .forEach { index.remove(it.uid) }
                photos.forEach(File::delete)
            }
        }

    protected fun open(route: NavKey) = compose.runOnIdle { pending = route }

    /** The canvas as it was last saved, or null before that. */
    protected fun saved(canvas: Uuid): PostcardDocument? =
        runBlocking { GlobalContext.get().get<PostcardRepository>().getPostcard(canvas) }
            ?.let { PostcardDocument.json.decodeFromString(PostcardDocument.serializer(), it.documentJson) }

    /** Turns the phone on its side and gives it a camera cutout, which is then at the side of the window. */
    protected fun sideways(check: () -> Unit) {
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
    protected fun waitForStillScreen() {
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

    protected fun savedImages(canvas: Uuid): List<Uri> {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val rows = context.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID), name, arrayOf("logdate-$canvas-%"), null)
        return assertNotNull(rows).use {
            buildList { while (it.moveToNext()) add(ContentUris.withAppendedId(images, it.getLong(0))) }
        }
    }

    protected fun isShown(match: SemanticsMatcher): Boolean = compose.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()

    protected fun waitFor(match: SemanticsMatcher) = compose.waitUntil("${match.description} shows", WAIT) { isShown(match) }

    /** Touches the button [label] names the way a finger does, so anything lying over it gets the touch instead. */
    protected fun tap(label: SemanticsMatcher) {
        val button = label and hasClickAction() and isEnabled()
        compose.waitUntil("one button that ${button.description}", WAIT) { compose.onAllNodes(button).fetchSemanticsNodes().size == 1 }
        // Buttons in a row that scrolls are brought into view first. Others have nothing to scroll.
        runCatching { compose.onNode(button).performScrollTo() }
        compose.waitForIdle()
        val middle = middleOf(button)
        device.click(middle.x.roundToInt(), middle.y.roundToInt())
        compose.waitForIdle()
    }

    /** Where the middle of what shows of [match] is on the screen. */
    protected fun middleOf(match: SemanticsMatcher): Offset {
        val node = compose.onNode(match).fetchSemanticsNode()
        // Menus have a window of their own.
        return node.boundsInWindow.center + node.positionOnScreen - node.positionInWindow
    }

    private fun showApp() {
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.matchMainActivitySoftInputMode()
        }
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

    protected fun capture(name: String) {
        val output = requireNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
        assertTrue(device.takeScreenshot(File(output, "$name.png")))
    }

    protected companion object {
        const val WAIT = 30_000L
        const val WORDS = "The lake was so quiet"
        val PHOTOS = mapOf("Orange hills" to "#F2A65A", "Teal hills" to "#7FB7BE", "Purple hills" to "#B8A1D9")
        private const val STILL_FOR = 700L
        private const val STILL_CHECKS = 15
    }
}
