package app.logdate.client.bubble

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.feature.editor.navigation.EditorLaunchMode
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class NewEntryBubbleNotifierTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifier =
        NewEntryBubbleNotifier(
            context,
            mockk<FeatureFlagStore>(relaxed = true),
            look = NewEntryBubbleLook("Floating entry", "New entry", android.R.drawable.ic_input_add, android.R.drawable.ic_input_add),
            registerChannel = {},
        )
    private val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Test
    fun `floating an entry posts a bubble that opens the new-entry window in the chosen mode`() {
        assertEquals(true, notifier.float(EditorLaunchMode.Camera))

        val posted = shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID)
        assertNotNull(posted, "No floating entry notification was posted")
        val bubble = assertNotNull(posted.bubbleMetadata, "The notification has no bubble")
        val opened = shadowOf(bubble.intent).savedIntent
        assertEquals(NewEntryBubbleActivity::class.java.name, opened.component?.className)
        assertEquals(EditorLaunchMode.Camera, launchModeFrom(opened))
        assertEquals(NewEntryBubbleNotifier.SHORTCUT_ID, posted.shortcutId)
    }

    @Test
    fun `floating an entry publishes the shortcut the bubble belongs to`() {
        notifier.float()

        val shortcut =
            context
                .getSystemService(ShortcutManager::class.java)
                .dynamicShortcuts
                .single { it.id == NewEntryBubbleNotifier.SHORTCUT_ID }
        assertEquals(FloatNewEntryActivity::class.java.name, shortcut.intent?.component?.className)
    }

    @Test
    fun `leaving the floating entry removes the bubble`() {
        notifier.float()
        notifier.dismiss()

        assertEquals(null, shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
    }

    @Test
    fun `floating reports failure while notifications are off so the entry opens as a window`() {
        shadowOf(notifications).setNotificationsEnabled(false)

        assertEquals(false, notifier.float())
        assertEquals(null, shadowOf(notifications).getNotification(NewEntryBubbleNotifier.NOTIFICATION_ID))
    }

    @Test
    fun `an intent without a known mode opens the usual way`() {
        assertEquals(EditorLaunchMode.Default, launchModeFrom(null))
        assertEquals(EditorLaunchMode.Default, launchModeFrom(Intent().putExtra(EXTRA_BUBBLE_LAUNCH_MODE, "Hologram")))
    }
}
