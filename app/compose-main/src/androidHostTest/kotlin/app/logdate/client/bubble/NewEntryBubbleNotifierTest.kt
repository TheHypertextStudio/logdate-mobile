package app.logdate.client.bubble

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import app.logdate.feature.editor.navigation.EditorLaunchMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class NewEntryBubbleNotifierTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifier =
        NewEntryBubbleNotifier(
            context,
            look =
                NewEntryBubbleLook(
                    "New entry",
                    "Your entry in progress",
                    android.R.drawable.ic_input_add,
                    android.R.drawable.ic_input_add,
                ),
            registerChannel = {},
        )
    private val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val draft = Uuid.parse("6f1c1f5e-0c1a-4c2b-9a51-7d7a3a0b5e11")

    @Test
    fun `floating an entry posts a bubble that continues that draft in the entry window`() {
        assertTrue(notifier.float(draft, EditorLaunchMode.Camera))

        val posted = assertNotNull(shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
        val bubble = assertNotNull(posted.bubbleMetadata, "The notification has no bubble")
        val opened = shadowOf(bubble.intent).savedIntent
        assertEquals(NewEntryBubbleActivity::class.java.name, opened.component?.className)
        assertEquals(draft, draftIdFrom(opened))
        // A draft continues as it was; the mode is only for an empty entry.
        assertEquals(EditorLaunchMode.Default, launchModeFrom(opened))
        assertEquals(NewEntryBubbleNotifier.SHORTCUT_ID, posted.shortcutId)
    }

    @Test
    fun `an empty entry floats in the chosen mode`() {
        notifier.float(draftId = null, launchMode = EditorLaunchMode.Camera)

        val posted = assertNotNull(shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
        val opened = shadowOf(posted.bubbleMetadata!!.intent).savedIntent
        assertNull(draftIdFrom(opened))
        assertEquals(EditorLaunchMode.Camera, launchModeFrom(opened))
    }

    @Test
    fun `the editor showing a floated draft is told to leave`() =
        runTest(UnconfinedTestDispatcher()) {
            val told = async { notifier.floated.first() }
            notifier.float(draft)
            assertEquals(draft, told.await())
        }

    @Test
    fun `closing the bubble removes it and its shortcut, so nothing is left in the launcher`() {
        notifier.float(draft)
        notifier.dismiss()

        assertNull(shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
        val shortcuts = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts
        assertTrue(shortcuts.none { it.id == NewEntryBubbleNotifier.SHORTCUT_ID })
    }

    @Test
    fun `with notifications off the entry opens as a regular window instead`() {
        shadowOf(notifications).setNotificationsEnabled(false)

        assertTrue(notifier.float(draft))
        assertNull(shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
        val started = assertNotNull(shadowOf(context).nextStartedActivity)
        assertEquals(NewEntryBubbleActivity::class.java.name, started.component?.className)
        assertEquals(draft, draftIdFrom(started))
    }

    @Test
    fun `an intent without a known mode or draft opens the usual way`() {
        assertEquals(EditorLaunchMode.Default, launchModeFrom(null))
        assertEquals(EditorLaunchMode.Default, launchModeFrom(Intent().putExtra(EXTRA_BUBBLE_LAUNCH_MODE, "Hologram")))
        assertNull(draftIdFrom(Intent().putExtra(EXTRA_BUBBLE_DRAFT_ID, "not-a-draft")))
    }
}
