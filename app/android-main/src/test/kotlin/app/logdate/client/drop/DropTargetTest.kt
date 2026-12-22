package app.logdate.client.drop

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.net.Uri
import android.view.DragEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import app.logdate.ui.common.DragContents
import app.logdate.ui.common.DroppedItem
import app.logdate.ui.common.dropTarget
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.DragEventBuilder
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertEquals

/** Android's own drag events reach the shared drop target with the files, the text and where they came from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DropTargetTest {
    private val offered = mutableListOf<DragContents>()
    private val active = mutableListOf<Boolean>()
    private val dropped = mutableListOf<List<DroppedItem>>()
    private var accepts = true

    private val screen: View by lazy {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val compose = ComposeView(activity)
        compose.setContent {
            Box(
                Modifier.fillMaxSize().dropTarget(
                    accepts = { drag -> accepts.also { offered += drag } },
                    onActiveChanged = active::add,
                    onDrop = { files -> dropped.add(files.items).also { files.release() } },
                ),
            )
        }
        activity.setContentView(compose)
        ShadowLooper.idleMainLooper()
        compose.getChildAt(0)
    }

    private val photo = Uri.parse("content://chat.example/beach.jpg")

    @Test
    fun aPhotoFromAnotherAppIsDroppedWithItsType() {
        drag(ClipData(ClipDescription("Chat", arrayOf("image/jpeg")), ClipData.Item(photo)))

        assertEquals(listOf(DragContents(listOf("image/jpeg"))), offered)
        assertEquals(true, active.first())
        assertEquals(false, active.last())
        assertEquals(listOf(listOf(DroppedItem("image/jpeg", photo.toString(), text = null))), dropped)
    }

    @Test
    fun logDatesOwnDragsAreKnown() {
        drag(ClipData(ClipDescription("LogDate media", arrayOf("image/jpeg")), ClipData.Item(photo)))
        assertEquals(true, offered.single().isFromLogDate)
    }

    @Test
    fun aDragThatIsNotWelcomeIsIgnored() {
        accepts = false
        drag(ClipData.newPlainText("Chat", "Hello"))
        assertEquals(emptyList(), active)
        assertEquals(emptyList(), dropped)
    }

    private fun drag(clip: ClipData) {
        send(DragEvent.ACTION_DRAG_STARTED, clip)
        send(DragEvent.ACTION_DRAG_ENTERED, clip)
        send(DragEvent.ACTION_DRAG_LOCATION, clip)
        send(DragEvent.ACTION_DROP, clip)
        send(DragEvent.ACTION_DRAG_ENDED, clip)
    }

    private fun send(
        action: Int,
        clip: ClipData,
    ) {
        val event =
            DragEventBuilder
                .newBuilder()
                .setAction(action)
                .setX(40f)
                .setY(40f)
                .setClipDescription(clip.description)
                .apply { if (action == DragEvent.ACTION_DROP) setClipData(clip) }
                .build()
        screen.dispatchDragEvent(event)
        ShadowLooper.idleMainLooper()
    }
}
