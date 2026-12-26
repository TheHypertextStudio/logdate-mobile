package app.logdate.client.e2e

import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.view.WindowInsets
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.feature.postcards.model.CanvasFormat
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Makes a carousel from a day's photos, saves it to the phone's photo library, and hands it to Android's share sheet. */
@RunWith(AndroidJUnit4::class)
class CarouselSaveAndShareE2ETest : CanvasOnAndroid() {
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

    private fun assertReadyForInstagram(image: Uri) {
        val bytes = assertNotNull(context.contentResolver.openInputStream(image)).use { it.readBytes() }
        val picture = assertNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(1080 to 1350, picture.width to picture.height)
        assertNull(ExifInterface(bytes.inputStream()).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    }
}
