package app.logdate.client.bubble

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.fragment.app.FragmentActivity
import app.logdate.client.handwriting.MlKitHandwritingReader
import app.logdate.client.launch.whenApplicationReady
import app.logdate.client.notifications.LogDateNotificationChannelKey
import app.logdate.client.notifications.LogDateNotificationRegistrar
import app.logdate.feature.editor.navigation.EditorLaunchMode
import app.logdate.feature.editor.navigation.EntryFloater
import app.logdate.feature.editor.navigation.NewEntryFlow
import app.logdate.feature.editor.navigation.NewEntryRequest
import app.logdate.ui.handwriting.LocalHandwritingReader
import app.logdate.ui.platform.enableTransparentSystemBars
import app.logdate.ui.theme.LogDateTheme
import io.github.aakira.napier.Napier
import io.github.vinceglb.filekit.core.FileKit
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.koin.android.ext.android.inject
import studio.hypertext.logdate.R
import kotlin.uuid.Uuid
import app.logdate.client.feature.widgets.R as WidgetResources

/** Height Android should give the expanded entry bubble, in dp. */
private const val NEW_ENTRY_BUBBLE_HEIGHT_DP = 640

/** Extra naming the [EditorLaunchMode] an empty floating entry opens in. */
internal const val EXTRA_BUBBLE_LAUNCH_MODE = "app.logdate.extra.BUBBLE_LAUNCH_MODE"

/** Extra naming the draft a floating entry continues. */
internal const val EXTRA_BUBBLE_DRAFT_ID = "app.logdate.extra.BUBBLE_DRAFT_ID"

/**
 * The window an entry floats in. It is the new-entry flow's own entry point, separate from the main
 * app's activity, and continues the entry that was floated in whatever mode it is in: writing,
 * voice (a running recording keeps going), photo or video, with the dock to switch. Leaving or
 * saving closes it.
 *
 * Declared disabled in the manifest; `PlatformComponentToggler` enables it while the
 * RECORDING_BUBBLE flag is on.
 */
class NewEntryBubbleActivity : FragmentActivity() {
    private val bubbles: NewEntryBubbleNotifier by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentSystemBars()
        whenApplicationReady {
            FileKit.init(this)
            val request = NewEntryRequest(launchMode = launchModeFrom(intent), draftId = draftIdFrom(intent)?.toString())
            setContent {
                LogDateTheme {
                    CompositionLocalProvider(LocalHandwritingReader provides MlKitHandwritingReader) {
                        NewEntryFlow(request = request, onBack = ::close, onSaved = ::close)
                    }
                }
            }
        }
    }

    private fun close() {
        bubbles.dismiss()
        finish()
    }
}

/**
 * Floats an entry in progress as a bubble running [NewEntryBubbleActivity].
 *
 * Android only floats conversation notifications, so the bubble is a `MessagingStyle` notification
 * tied to a long-lived shortcut with a `Person`. The shortcut exists only while an entry floats, so
 * it never sits in the launcher. Where LogDate's notifications are off, the entry opens in the same
 * window as a regular one instead.
 */
class NewEntryBubbleNotifier(
    private val context: Context,
    private val look: NewEntryBubbleLook = NewEntryBubbleLook.from(context),
    private val registerChannel: () -> Unit = {
        LogDateNotificationRegistrar(context).registerChannel(LogDateNotificationChannelKey.FLOATING_RECORDER)
    },
) : EntryFloater {
    private val floatedDrafts = MutableSharedFlow<Uuid>(extraBufferCapacity = 8)
    override val floated: SharedFlow<Uuid> = floatedDrafts.asSharedFlow()

    override fun float(
        draftId: Uuid?,
        launchMode: EditorLaunchMode,
    ): Boolean {
        // A draft continues as it is; only an empty entry opens in a chosen mode.
        val window = windowIntent(draftId, if (draftId == null) launchMode else EditorLaunchMode.Default)
        val shown = bubble(window) || openWindow(window)
        if (shown && draftId != null) floatedDrafts.tryEmit(draftId)
        return shown
    }

    /** Removes the bubble and its shortcut. */
    fun dismiss() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        runCatching { ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(SHORTCUT_ID)) }
            .onFailure { error -> Napier.w("Entry bubble shortcut could not be removed", error) }
    }

    @SuppressLint("MissingPermission")
    private fun bubble(window: Intent): Boolean {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) {
            Napier.i("Entry opens as a window: notifications are off for LogDate")
            return false
        }
        return runCatching {
            registerChannel()
            publishShortcut()
            notifications.notify(NOTIFICATION_ID, bubbleNotification(window))
        }.onFailure { error -> Napier.e("Entry bubble could not be posted", error) }
            .isSuccess
    }

    private fun openWindow(window: Intent): Boolean =
        runCatching { context.startActivity(Intent(window).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { error -> Napier.e("Entry window could not be opened", error) }
            .isSuccess

    private fun windowIntent(
        draftId: Uuid?,
        launchMode: EditorLaunchMode,
    ): Intent =
        Intent(context, NewEntryBubbleActivity::class.java)
            .putExtra(EXTRA_BUBBLE_LAUNCH_MODE, launchMode.name)
            .apply { draftId?.let { putExtra(EXTRA_BUBBLE_DRAFT_ID, it.toString()) } }

    private fun person(): Person =
        Person
            .Builder()
            .setName(look.title)
            .setIcon(icon())
            .setKey(SHORTCUT_ID)
            .setImportant(true)
            .build()

    private fun icon(): IconCompat = IconCompat.createWithResource(context, look.icon)

    private fun publishShortcut() {
        ShortcutManagerCompat.pushDynamicShortcut(
            context,
            ShortcutInfoCompat
                .Builder(context, SHORTCUT_ID)
                .setShortLabel(look.title)
                .setIcon(icon())
                .setLongLived(true)
                .setPerson(person())
                .setLocusId(LocusIdCompat(SHORTCUT_ID))
                .setIntent(Intent(Intent.ACTION_VIEW).setClass(context, NewEntryBubbleActivity::class.java))
                .build(),
        )
    }

    private fun bubbleNotification(window: Intent): Notification {
        val person = person()
        val bubbleIntent =
            PendingIntent.getActivity(
                context,
                0,
                window,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        val bubble =
            NotificationCompat.BubbleMetadata
                .Builder(bubbleIntent, icon())
                .setDesiredHeight(NEW_ENTRY_BUBBLE_HEIGHT_DP)
                .setAutoExpandBubble(true)
                .setSuppressNotification(true)
                .build()
        val style =
            NotificationCompat
                .MessagingStyle(person)
                .addMessage(look.message, System.currentTimeMillis(), person)
        return NotificationCompat
            .Builder(context, LogDateNotificationChannelKey.FLOATING_RECORDER.id)
            .setSmallIcon(look.smallIcon)
            .setContentTitle(look.title)
            .setContentIntent(bubbleIntent)
            .setShortcutId(SHORTCUT_ID)
            .setLocusId(LocusIdCompat(SHORTCUT_ID))
            .addPerson(person)
            .setStyle(style)
            .setBubbleMetadata(bubble)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .build()
    }

    companion object {
        const val SHORTCUT_ID = "entry_bubble"
        val NOTIFICATION_ID = LogDateNotificationChannelKey.FLOATING_RECORDER.notificationId ?: 1005
    }
}

/** The entry bubble's name, notification text and icons. */
data class NewEntryBubbleLook(
    val title: String,
    val message: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val smallIcon: Int,
) {
    companion object {
        fun from(context: Context) =
            NewEntryBubbleLook(
                title = context.getString(R.string.entry_bubble_title),
                message = context.getString(R.string.entry_bubble_message),
                icon = WidgetResources.drawable.ic_shortcut_new_entry,
                smallIcon = R.drawable.ic_tile_new_entry,
            )
    }
}

/** The launch mode a bubble intent names, or the person's usual one. */
internal fun launchModeFrom(intent: Intent?): EditorLaunchMode =
    intent
        ?.getStringExtra(EXTRA_BUBBLE_LAUNCH_MODE)
        ?.let { name -> EditorLaunchMode.entries.firstOrNull { it.name == name } }
        ?: EditorLaunchMode.Default

/** The draft a bubble intent continues, if it names a valid one. */
internal fun draftIdFrom(intent: Intent?): Uuid? =
    intent?.getStringExtra(EXTRA_BUBBLE_DRAFT_ID)?.let { runCatching { Uuid.parse(it) }.getOrNull() }
