package app.logdate.client.e2e

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.client.ambient.AMBIENT_PROMPT_TARGET_DRAFT
import app.logdate.client.ambient.AMBIENT_PROMPT_TARGET_EVENT_DETAIL
import app.logdate.client.ambient.AMBIENT_PROMPT_TARGET_MEMORY_RECALL
import app.logdate.client.ambient.AMBIENT_PROMPT_TARGET_NEW_ENTRY
import app.logdate.client.ambient.EXTRA_AMBIENT_PROMPT_DRAFT_ID
import app.logdate.client.ambient.EXTRA_AMBIENT_PROMPT_EVENT_ID
import app.logdate.client.ambient.EXTRA_AMBIENT_PROMPT_RECALL_DATE
import app.logdate.client.ambient.EXTRA_AMBIENT_PROMPT_TARGET
import app.logdate.client.feature.widgets.EXTRA_WIDGET_NOTE_ID
import app.logdate.client.feature.widgets.NAV_SOURCE_FIXED_MEMORY_WIDGET
import app.logdate.client.feature.widgets.NAV_SOURCE_NEW_ENTRY_WIDGET
import app.logdate.client.location.tracking.NAV_SOURCE_LOCATION_HISTORY
import app.logdate.client.media.audio.EXTRA_NOTE_ID
import app.logdate.client.media.audio.NAV_SOURCE_AUDIO_PLAYBACK
import app.logdate.client.resolveMainActivityNavKey
import app.logdate.client.rewind.EXTRA_REWIND_NOTIFICATION_ID
import app.logdate.client.rewind.EXTRA_REWIND_NOTIFICATION_TARGET
import app.logdate.client.rewind.REWIND_NOTIFICATION_TARGET_DETAIL
import app.logdate.client.ui.navigation.LocationTimelineRoute
import app.logdate.client.ui.navigation.SearchRoute
import app.logdate.feature.core.export.ExportNotificationHelper
import app.logdate.feature.core.notifications.NAV_SOURCE_DATA_TRANSFER
import app.logdate.feature.core.restore.RestoreNotificationHelper
import app.logdate.feature.core.restore.RestoreStage
import app.logdate.feature.core.settings.navigation.ExportSettingsRoute
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.journals.navigation.JournalDetailsRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.navigation.TimelineDetailRoute
import org.junit.runner.RunWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import app.logdate.client.feature.widgets.EXTRA_NAV_SOURCE as EXTRA_WIDGET_NAV_SOURCE
import app.logdate.client.location.tracking.EXTRA_NAV_SOURCE as EXTRA_LOCATION_NAV_SOURCE
import app.logdate.client.media.audio.EXTRA_NAV_SOURCE as EXTRA_AUDIO_NAV_SOURCE
import app.logdate.feature.core.notifications.EXTRA_NAV_SOURCE as EXTRA_DATA_TRANSFER_NAV_SOURCE

@RunWith(AndroidJUnit4::class)
class MainActivityNavIntentResolverTest {
    @Test
    fun `recording notification returns to its exact draft without starting another take`() {
        val draft = Uuid.random()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent =
            app.logdate.client.media.audio
                .recordingReturnIntent(context, draft)
        assertNull(intent.data, "Recording return must reuse the main document, not open a second task")
        assertEquals(
            app.logdate.feature.editor.navigation
                .EntryEditorRoute(draftId = draft.toString(), resumeRecording = true),
            resolveMainActivityNavKey(intent),
        )
        intent.putExtra(app.logdate.client.media.audio.EXTRA_RECORDING_DRAFT_ID, "invalid")
        assertNull(resolveMainActivityNavKey(intent))
    }

    @Test
    fun `fixed memory widget opens the exact selected entry`() {
        val noteId = Uuid.random()
        assertEquals(
            NoteDetailRoute(noteId),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_WIDGET_NAV_SOURCE, NAV_SOURCE_FIXED_MEMORY_WIDGET)
                    putExtra(EXTRA_WIDGET_NOTE_ID, noteId.toString())
                },
            ),
        )
    }

    @Test
    fun `new entry widget opens photo first with the selected input`() {
        val photoUri = "content://media/external/images/media/42"
        assertEquals(
            app.logdate.feature.editor.navigation
                .EntryEditorRoute(
                    launchMode = app.logdate.feature.editor.navigation.EditorLaunchMode.Text,
                    promptPhotoUri = photoUri,
                ),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_WIDGET_NAV_SOURCE, NAV_SOURCE_NEW_ENTRY_WIDGET)
                    putExtra(app.logdate.client.feature.widgets.EXTRA_WIDGET_PHOTO_URI, photoUri)
                },
            ),
        )
        assertEquals(
            app.logdate.feature.editor.navigation.EntryEditorRoute(
                launchMode = app.logdate.feature.editor.navigation.EditorLaunchMode.Voice,
                promptPhotoUri = photoUri,
            ),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_WIDGET_NAV_SOURCE, NAV_SOURCE_NEW_ENTRY_WIDGET)
                    putExtra(app.logdate.client.feature.widgets.EXTRA_WIDGET_PHOTO_URI, photoUri)
                    putExtra(app.logdate.client.feature.widgets.EXTRA_WIDGET_RECORD, true)
                },
            ),
        )
    }

    @Test
    fun `new entry camera action opens camera capture`() {
        assertEquals(
            app.logdate.feature.editor.navigation.EntryEditorRoute(
                launchMode = app.logdate.feature.editor.navigation.EditorLaunchMode.Camera,
            ),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_WIDGET_NAV_SOURCE, NAV_SOURCE_NEW_ENTRY_WIDGET)
                    putExtra(app.logdate.client.feature.widgets.EXTRA_WIDGET_CAMERA, true)
                },
            ),
        )
    }

    @Test
    fun `capture action opens the editor in the requested mode with the journal selected`() {
        val journalId = Uuid.random()
        assertEquals(
            app.logdate.feature.editor.navigation.EntryEditorRoute(
                launchMode = app.logdate.feature.editor.navigation.EditorLaunchMode.Voice,
                journalIds = listOf(journalId.toString()),
            ),
            resolveMainActivityNavKey(
                Intent(app.logdate.client.capture.ACTION_CAPTURE).apply {
                    putExtra(app.logdate.client.capture.EXTRA_CAPTURE_MODE, "voice")
                    putExtra(app.logdate.client.capture.EXTRA_CAPTURE_JOURNAL_ID, journalId.toString())
                },
            ),
        )
    }

    @Test
    fun `capture deep link opens the editor in the requested mode`() {
        assertEquals(
            app.logdate.feature.editor.navigation.EntryEditorRoute(
                launchMode = app.logdate.feature.editor.navigation.EditorLaunchMode.Video,
            ),
            resolveMainActivityNavKey(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("logdate://capture/video"))),
        )
    }

    @Test
    fun `custom scheme journal intent resolves journal details route`() {
        val journalId = Uuid.random()

        assertEquals(
            JournalDetailsRoute(journalId),
            resolveMainActivityNavKey(
                Intent(Intent.ACTION_VIEW, Uri.parse("logdate://journal/$journalId")),
            ),
        )
    }

    @Test
    fun `custom scheme search intent resolves search route`() {
        assertEquals(
            SearchRoute(
                query = "lanterns",
                typeFtsValues = listOf("text_note", "media_caption"),
                dateRangeName = "Today",
            ),
            resolveMainActivityNavKey(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("logdate://search?q=lanterns&type=text_note,media_caption&date=Today"),
                ),
            ),
        )
    }

    @Test
    fun `web day intent resolves timeline detail route`() {
        val date = "2026-06-15"

        assertEquals(
            TimelineDetailRoute(date),
            resolveMainActivityNavKey(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://logdate.app/day/$date")),
            ),
        )
    }

    @Test
    fun `custom scheme location intent resolves location timeline route`() {
        assertEquals(
            LocationTimelineRoute,
            resolveMainActivityNavKey(
                Intent(Intent.ACTION_VIEW, Uri.parse("logdate://location")),
            ),
        )
    }

    @Test
    fun `ambient prompt new entry intent resolves entry editor route`() {
        assertEquals(
            app.logdate.feature.editor.navigation
                .EntryEditorRoute(),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_AMBIENT_PROMPT_TARGET, AMBIENT_PROMPT_TARGET_NEW_ENTRY)
                },
            ),
        )
    }

    @Test
    fun `ambient prompt draft intent resolves entry editor route with draft id`() {
        val draftId = Uuid.random().toString()

        assertEquals(
            app.logdate.feature.editor.navigation
                .EntryEditorRoute(draftId = draftId),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_AMBIENT_PROMPT_TARGET, AMBIENT_PROMPT_TARGET_DRAFT)
                    putExtra(EXTRA_AMBIENT_PROMPT_DRAFT_ID, draftId)
                },
            ),
        )
    }

    @Test
    fun `ambient prompt memory recall intent resolves timeline detail route`() {
        val date = "2026-06-15"

        assertEquals(
            TimelineDetailRoute(date),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_AMBIENT_PROMPT_TARGET, AMBIENT_PROMPT_TARGET_MEMORY_RECALL)
                    putExtra(EXTRA_AMBIENT_PROMPT_RECALL_DATE, date)
                },
            ),
        )
    }

    @Test
    fun `ambient prompt event intent resolves event detail route`() {
        val eventId = "event-123"

        assertEquals(
            EventDetailRoute(eventId),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_AMBIENT_PROMPT_TARGET, AMBIENT_PROMPT_TARGET_EVENT_DETAIL)
                    putExtra(EXTRA_AMBIENT_PROMPT_EVENT_ID, eventId)
                },
            ),
        )
    }

    @Test
    fun `audio playback notification intent resolves note detail route`() {
        val noteId = Uuid.random().toString()

        assertEquals(
            NoteDetailRoute(Uuid.parse(noteId)),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_AUDIO_NAV_SOURCE, NAV_SOURCE_AUDIO_PLAYBACK)
                    putExtra(EXTRA_NOTE_ID, noteId)
                },
            ),
        )
    }

    @Test
    fun `location history notification intent resolves location timeline route`() {
        assertEquals(
            LocationTimelineRoute,
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_LOCATION_NAV_SOURCE, NAV_SOURCE_LOCATION_HISTORY)
                },
            ),
        )
    }

    @Test
    fun `rewind notification intent resolves rewind detail route`() {
        val rewindId = Uuid.random()

        assertEquals(
            RewindDetailRoute(rewindId),
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_REWIND_NOTIFICATION_TARGET, REWIND_NOTIFICATION_TARGET_DETAIL)
                    putExtra(EXTRA_REWIND_NOTIFICATION_ID, rewindId.toString())
                },
            ),
        )
    }

    @Test
    fun `data transfer notification intent resolves export settings route`() {
        assertEquals(
            ExportSettingsRoute,
            resolveMainActivityNavKey(
                Intent().apply {
                    putExtra(EXTRA_DATA_TRANSFER_NAV_SOURCE, NAV_SOURCE_DATA_TRANSFER)
                },
            ),
        )
    }

    @Test
    fun `data transfer notification helpers include launch intents`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        assertNotNull(
            ExportNotificationHelper(context, Uuid.random())
                .createForegroundInfo(10, "Exporting")
                .notification
                .contentIntent,
        )
        assertNotNull(
            RestoreNotificationHelper(context, Uuid.random())
                .createForegroundInfo(RestoreStage.PREPARING)
                .notification
                .contentIntent,
        )
    }

    @Test
    fun `unrelated intent returns null`() {
        assertNull(resolveMainActivityNavKey(Intent()))
        assertNull(resolveMainActivityNavKey(Intent(Intent.ACTION_MAIN)))
        assertNull(resolveMainActivityNavKey(Intent().apply { putExtra("something", "else") }))
        assertNull(resolveMainActivityNavKey(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))))
        assertNull(resolveMainActivityNavKey(Intent(Intent.ACTION_VIEW, Uri.parse("logdate://unknown/path"))))
        assertNull(
            resolveMainActivityNavKey(
                Intent().apply { putExtra(EXTRA_REWIND_NOTIFICATION_TARGET, "not_rewind_detail") },
            ),
        )
    }
}
