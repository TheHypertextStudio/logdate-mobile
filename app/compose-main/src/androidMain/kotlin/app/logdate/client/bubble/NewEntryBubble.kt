package app.logdate.client.bubble

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.fragment.app.FragmentActivity
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.launch.whenApplicationReady
import app.logdate.client.notifications.LogDateNotificationChannelKey
import app.logdate.client.notifications.LogDateNotificationRegistrar
import app.logdate.feature.editor.navigation.EditorLaunchMode
import app.logdate.feature.editor.navigation.NewEntryFlow
import app.logdate.feature.editor.navigation.NewEntryRequest
import app.logdate.ui.platform.enableTransparentSystemBars
import app.logdate.ui.theme.LogDateTheme
import io.github.aakira.napier.Napier
import io.github.vinceglb.filekit.core.FileKit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import studio.hypertext.logdate.R
import app.logdate.client.feature.widgets.R as WidgetResources

/** Height Android should give the expanded new-entry bubble, in dp. */
private const val NEW_ENTRY_BUBBLE_HEIGHT_DP = 640

/** Extra naming the [EditorLaunchMode] a floating entry opens in. */
internal const val EXTRA_BUBBLE_LAUNCH_MODE = "app.logdate.extra.BUBBLE_LAUNCH_MODE"

/**
 * The new-entry window that floats as a bubble. It is its own entry point, separate from the main
 * app, and hosts the whole new-entry flow: write, voice, photo and video, with the dock to switch.
 * Leaving or saving closes the bubble.
 *
 * Declared disabled in the manifest; `PlatformComponentToggler` enables it while the
 * RECORDING_BUBBLE flag is on.
 */
class NewEntryBubbleActivity : FragmentActivity() {
    private val notifier: NewEntryBubbleNotifier by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentSystemBars()
        whenApplicationReady {
            FileKit.init(this)
            val request = NewEntryRequest(launchMode = launchModeFrom(intent))
            setContent {
                LogDateTheme {
                    NewEntryFlow(request = request, onBack = ::close, onSaved = ::close)
                }
            }
        }
    }

    private fun close() {
        notifier.dismiss()
        finish()
    }
}

/**
 * Floats a new entry and closes at once. The "Floating entry" launcher shortcut opens it, because
 * only the app can post the notification a bubble needs. Where LogDate's notifications are off, the
 * same new entry opens as a window instead.
 */
class FloatNewEntryActivity : FragmentActivity() {
    private val notifier: NewEntryBubbleNotifier by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        whenApplicationReady {
            val mode = launchModeFrom(intent)
            if (!notifier.float(mode)) {
                startActivity(
                    Intent(this, NewEntryBubbleActivity::class.java)
                        .putExtra(EXTRA_BUBBLE_LAUNCH_MODE, mode.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            finish()
        }
    }
}

/**
 * Posts and removes the floating new entry, and keeps its launcher shortcut in step with the flag.
 *
 * Android only floats conversation notifications, so the bubble is a `MessagingStyle` notification
 * tied to a long-lived "Floating entry" shortcut with a `Person` of the same name. That shortcut is
 * also how the person floats an entry from the launcher.
 */
class NewEntryBubbleNotifier(
    private val context: Context,
    private val flags: FeatureFlagStore,
    private val look: NewEntryBubbleLook = NewEntryBubbleLook.from(context),
    private val registerChannel: () -> Unit = {
        LogDateNotificationRegistrar(context).registerChannel(LogDateNotificationChannelKey.FLOATING_RECORDER)
    },
) {
    private var job: Job? = null

    /** Publishes the launcher shortcut while bubbles are on and removes it while they are off. */
    fun start(scope: CoroutineScope) {
        if (job != null) return
        job =
            scope.launch {
                flags.observe(FeatureFlag.RECORDING_BUBBLE).distinctUntilChanged().collect { enabled ->
                    runCatching { if (enabled) publishShortcut() else removeShortcut() }
                        .onFailure { error -> Napier.e("Floating entry shortcut could not be updated", error) }
                }
            }
    }

    /**
     * Floats a new entry that opens in [mode]. Returns false when it could not be posted, such as
     * while LogDate's notifications are off, so the caller can open the entry another way.
     */
    @SuppressLint("MissingPermission")
    fun float(mode: EditorLaunchMode = EditorLaunchMode.Default): Boolean {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) {
            Napier.w("Floating entry not shown: notifications are off for LogDate")
            return false
        }
        return runCatching {
            registerChannel()
            publishShortcut()
            notifications.notify(NOTIFICATION_ID, bubbleNotification(mode))
        }.onFailure { error -> Napier.e("Floating entry could not be posted", error) }
            .isSuccess
    }

    /** Removes the floating entry. The launcher shortcut stays so the person can float another. */
    fun dismiss() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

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
        val title = look.title
        ShortcutManagerCompat.pushDynamicShortcut(
            context,
            ShortcutInfoCompat
                .Builder(context, SHORTCUT_ID)
                .setShortLabel(title)
                .setIcon(icon())
                .setLongLived(true)
                .setPerson(person())
                .setLocusId(LocusIdCompat(SHORTCUT_ID))
                .setIntent(Intent(Intent.ACTION_VIEW).setClass(context, FloatNewEntryActivity::class.java))
                .build(),
        )
    }

    private fun removeShortcut() {
        dismiss()
        ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(SHORTCUT_ID))
    }

    private fun bubbleNotification(mode: EditorLaunchMode): Notification {
        val person = person()
        val bubbleIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, NewEntryBubbleActivity::class.java).putExtra(EXTRA_BUBBLE_LAUNCH_MODE, mode.name),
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
        const val SHORTCUT_ID = "floating_entry"
        const val NOTIFICATION_ID = 1006
    }
}

/** The floating entry's name, notification text and icons. */
data class NewEntryBubbleLook(
    val title: String,
    val message: String,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val smallIcon: Int,
) {
    companion object {
        fun from(context: Context) =
            NewEntryBubbleLook(
                title = context.getString(R.string.new_entry_bubble_title),
                message = context.getString(R.string.new_entry_bubble_message),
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
