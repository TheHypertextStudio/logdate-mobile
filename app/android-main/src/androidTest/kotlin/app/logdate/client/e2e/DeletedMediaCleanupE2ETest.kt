package app.logdate.client.e2e

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.domain.media.AddMediaUseCase
import app.logdate.client.domain.media.AddedMedia
import app.logdate.client.domain.notes.RemoveNoteUseCase
import app.logdate.client.repository.journals.EntryDraftRepository
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.core.GlobalAppUiLoadedState
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.ui.CanvasStart
import app.logdate.navigation.LogDateNavDisplay
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Adds photos from the gallery, puts them on a carousel, on a postcard and in an unfinished entry, deletes
 * their entries, and runs the app's own job that erases files. An erased file can't be recovered, so this
 * checks the files themselves.
 */
@RunWith(AndroidJUnit4::class)
class DeletedMediaCleanupE2ETest {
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
    private val work get() = WorkManager.getInstance(context)
    private val koin get() = GlobalContext.get()
    private val postcards get() = koin.get<PostcardRepository>()
    private val drafts get() = koin.get<EntryDraftRepository>()

    @Test
    fun onlyThePhotoNothingUsesIsErased(): Unit =
        runBlocking {
            requireDisposableDevice()
            // The app schedules its jobs a moment after its first screen.
            withTimeout(30.seconds) { work.getWorkInfosForUniqueWorkFlow(JOB).first { jobs -> jobs.any { !it.state.isFinished } } }
            val canvas = Uuid.random()
            val postcard = Uuid.random()
            var draft: Uuid? = null
            val gallery = mutableListOf<Uri>()
            val added = mutableListOf<AddedMedia>()
            try {
                gallery += galleryPhoto(Color.RED, "2025:03:01 12:00:00")
                gallery += galleryPhoto(Color.GREEN, "2025:03:02 12:00:00")
                gallery += galleryPhoto(Color.BLUE, "2025:03:03 12:00:00")
                gallery += galleryPhoto(Color.YELLOW, "2025:03:04 12:00:00")
                gallery += galleryPhoto(Color.CYAN, "2025:03:05 12:00:00")
                gallery += galleryPhoto(Color.MAGENTA, "2025:03:06 12:00:00")
                gallery += galleryPhoto(Color.GRAY, "2025:03:07 12:00:00")
                added += koin.get<AddMediaUseCase>()(gallery.map(Uri::toString)).added
                assertEquals(gallery.size, added.size)
                val (unused, onCarousel, leftover, unexplained) = added
                val (onPostcard, inDraft, inEntry) = added.drop(4)
                assertEquals(gallery.size, added.map(::storedFile).toSet().size)
                added.forEach { assertPicture(storedFile(it), "The photo was not copied into LogDate") }

                showApp()
                saveCanvas(canvas, CanvasStart.Day(LocalDate(2025, 3, 2)))
                val saved = assertNotNull(postcards.getPostcard(canvas)).documentJson
                assertTrue(storedFile(onCarousel).name in saved, "The carousel does not hold the photo")
                assertFalse(storedFile(unused).name in saved)

                saveCanvas(postcard, CanvasStart.Day(LocalDate(2025, 3, 5), CanvasFormat.POSTCARD))
                assertTrue(storedFile(onPostcard).name in assertNotNull(postcards.getPostcard(postcard)).documentJson)
                draft = drafts.createDraft(listOf(assertNotNull(koin.get<JournalNotesRepository>().getNoteById(inDraft.noteId))))

                deleteAsEarlierVersionsDid(leftover)
                deleteAsEarlierVersionsDid(onPostcard)
                deleteAsEarlierVersionsDid(inDraft)
                removeEverySign(unexplained)
                updateFromAnEarlierVersion()
                assertTrue(inLibrary(leftover))
                koin.get<RemoveNoteUseCase>()(unused.noteId)
                koin.get<RemoveNoteUseCase>()(onCarousel.noteId)

                runJob()
                added.forEach { assertPicture(storedFile(it), "Erased before a day had passed") }

                aDayPasses()
                runJob()
                assertFalse(storedFile(unused).exists(), "The deleted photo is still on the phone")
                assertPicture(storedFile(onCarousel), "A photo on a carousel was erased")
                assertPicture(storedFile(onPostcard), "A photo on a postcard was erased")
                assertPicture(storedFile(inDraft), "A photo in an unfinished entry was erased")
                assertPicture(storedFile(inEntry), "A photo in a saved entry was erased")
                assertTrue(inLibrary(inEntry), "A saved entry's photo left the Library")
                assertFalse(storedFile(leftover).exists(), "The photo from an earlier deletion is still on the phone")
                assertFalse(inLibrary(leftover), "The photo from an earlier deletion is still in the Library")
                assertPicture(storedFile(unexplained), "A photo with no sign of a deletion was erased")
                gallery.forEach(::assertInGallery)

                postcards.deletePostcard(canvas)
                aDayPasses()
                runJob()
                assertFalse(storedFile(onCarousel).exists(), "The photo stayed after its carousel was deleted")
                assertPicture(storedFile(unexplained), "A photo with no sign of a deletion was erased")
                gallery.forEach(::assertInGallery)
            } finally {
                postcards.deletePostcard(canvas)
                postcards.deletePostcard(postcard)
                draft?.let { drafts.deleteDraft(it) }
                added.forEach { koin.get<RemoveNoteUseCase>()(it.noteId) }
                added.forEach { storedFile(it).delete() }
                gallery.forEach { context.contentResolver.delete(it, null, null) }
            }
        }

    /**
     * This erases files, so it runs on an emulator, or on a phone kept for tests when the run says
     * `-e disposablePhone true`. The app shows over the lock screen, so nobody has to unlock that phone.
     */
    private fun requireDisposableDevice() {
        val emulator = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
        val testPhone = InstrumentationRegistry.getArguments().getString("disposablePhone") == "true"
        require(emulator || testPhone) { "Run this only on an emulator or a phone kept for tests" }
        compose.runOnUiThread {
            compose.activity.setShowWhenLocked(true)
            compose.activity.setTurnScreenOn(true)
        }
    }

    /** A photo in the phone's gallery, with the date its camera wrote. */
    private fun galleryPhoto(
        color: Int,
        takenAt: String,
    ): Uri {
        val file = File(context.cacheDir, "deleted-media-${Uuid.random()}.jpg")
        try {
            val picture = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, takenAt)
                setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+00:00")
                saveAttributes()
            }
            val resolver = context.contentResolver
            val details =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val uri = assertNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details))
            assertNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } finally {
            file.delete()
        }
    }

    /** Makes a carousel or a postcard from [start] in the editor, and leaves the editor, which saves it. */
    private suspend fun saveCanvas(
        canvas: Uuid,
        start: CanvasStart,
    ) {
        compose.waitUntil(WAIT) { current == HomeRoute }
        compose.runOnIdle { pending = PostcardEditorRoute(canvas.toString(), start) }
        val share = (hasText("Share") or hasContentDescription("Share")) and hasClickAction() and isEnabled()
        compose.waitUntil(WAIT) { compose.onAllNodes(share).fetchSemanticsNodes().isNotEmpty() }
        device.pressBack()
        compose.waitUntil(WAIT) { current == HomeRoute }
        withTimeout(30.seconds) { postcards.observePostcard(canvas).first { it != null } }
    }

    /** Earlier versions took the entry out of the database, and left its photo in the Library. */
    private suspend fun deleteAsEarlierVersionsDid(item: AddedMedia) {
        koin.get<LogDateDatabase>().imageNoteDao().removeNote(item.noteId)
    }

    private suspend fun removeEverySign(item: AddedMedia) {
        deleteAsEarlierVersionsDid(item)
        val index = koin.get<LogDateDatabase>().indexedMediaDao()
        libraryPlaces(item).also { assertEquals(1, it.size) }.forEach { index.removeImageByUri(it) }
    }

    /** The app looks for leftovers once, and may have done so when this install first opened. */
    private fun updateFromAnEarlierVersion() {
        val looked = File(context.noBackupFilesDir, "media-reclamation/leftovers-recorded")
        assertTrue(!looked.exists() || looked.delete())
    }

    private suspend fun inLibrary(item: AddedMedia): Boolean = libraryPlaces(item).isNotEmpty()

    /** The Library writes a file's place differently from [AddedMedia.uri], so this goes by the file's name. */
    private suspend fun libraryPlaces(item: AddedMedia): List<String> =
        koin
            .get<LogDateDatabase>()
            .indexedMediaDao()
            .getAllIndexedImages()
            .first()
            .map { it.uri }
            .filter { it.endsWith("/" + storedFile(item).name) }

    /** The app counts the day from the dates of these files. */
    private fun aDayPasses() {
        val before = System.currentTimeMillis() - 2.days.inWholeMilliseconds
        File(context.noBackupFilesDir, "media-reclamation")
            .walk()
            .filter { it.extension == "candidate" || it.extension == "ticket" }
            .forEach { assertTrue(it.setLastModified(before)) }
    }

    /** Runs the job through WorkManager, as the phone does. */
    private suspend fun runJob() {
        val request = OneTimeWorkRequest.Builder(Class.forName(WORKER).asSubclass(ListenableWorker::class.java)).build()
        work.enqueue(request)
        val finished = withTimeout(60.seconds) { work.getWorkInfoByIdFlow(request.id).first { it?.state?.isFinished == true } }
        assertEquals(WorkInfo.State.SUCCEEDED, finished?.state)
    }

    private fun storedFile(item: AddedMedia): File {
        val name = item.uri.substringAfterLast('/')
        return File(context.filesDir, "media/objects/sha256/${name.take(2)}/$name")
    }

    private fun assertPicture(
        file: File,
        otherwise: String,
    ) {
        assertNotNull(BitmapFactory.decodeFile(file.path), otherwise)
    }

    private fun assertInGallery(photo: Uri) {
        val picture = context.contentResolver.openInputStream(photo)?.use(BitmapFactory::decodeStream)
        assertNotNull(picture, "A gallery photo was erased")
    }

    private fun showApp() {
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

    private companion object {
        const val JOB = "logdate:storage:deleted-media"
        const val WORKER = "app.logdate.client.storage.DeletedMediaCleanupWorker"
        const val WAIT = 30_000L
    }
}
