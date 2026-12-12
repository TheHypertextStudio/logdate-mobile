package app.logdate.client.e2e

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.logdate.client.EditorActivity
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.media.audio.AudioDurationResolver
import app.logdate.client.media.audio.AudioRecordingManager
import app.logdate.client.repository.journals.EntryDraftRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.PendingMediaType
import app.logdate.feature.editor.ui.editor.DraftState
import app.logdate.feature.editor.ui.editor.EntryEditorViewModel
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.androidx.viewmodel.ext.android.getViewModel
import org.koin.core.context.GlobalContext
import java.io.File
import java.util.regex.Pattern
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Exercises native microphone capture and durable saving; level-policy fixtures run separately. */
@LargeTest
@RunWith(AndroidJUnit4::class)
class QuietSaveRuntimeE2ETest {
    @get:Rule(order = 0)
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(
            Manifest.permission.RECORD_AUDIO,
        )

    /** A journey takes about four minutes on a hosted emulator; past ten, keep evidence and stop. */
    @get:Rule(order = 1)
    val hang = HangEvidenceTimeout(minutes = 10)

    @Test
    fun nativeQuietRecordingIsSavedWhileLockedAndOpensFromItsNotification() =
        verifyQuietRecording(injectEncoderBackpressure = false)

    @Test
    fun encoderBackpressureCannotShortenTheSavedQuietWindow() = verifyQuietRecording(injectEncoderBackpressure = true)

    private fun verifyQuietRecording(injectEncoderBackpressure: Boolean) =
        runBlocking<Unit> {
            check(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish") {
                "Quiet Save acceptance requires an emulator"
            }
            val context = ApplicationProvider.getApplicationContext<Context>()
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            val scenario = ActivityScenario.launch(EditorActivity::class.java)
            var durationEvidence: QuietSaveDurationEvidence? = null
            var encoderBackpressure: QuietSaveEncoderBackpressure? = null
            try {
                val koin = GlobalContext.get()
                // Quiet Save is available by default; the test never turns its rollout switch on.
                assertTrue(koin.get<FeatureFlagStore>().isEnabled(FeatureFlag.QUIET_SAVE))
                val optOut = InstrumentationRegistry.getArguments().getString("logdate.quietSaveOptOut") == "true"
                val expectNotification =
                    InstrumentationRegistry.getArguments().getString("logdate.quietSaveNotification") != "false"
                if (expectNotification) {
                    // Clearing app data between tests, as release acceptance does, also takes back
                    // the permission granted at install. Revoking would end this process, so the
                    // denied scenario still relies on the runner.
                    InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                        context.packageName,
                        Manifest.permission.POST_NOTIFICATIONS,
                    )
                }
                assertEquals(
                    expectNotification,
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED,
                )
                koin.get<LogdatePreferencesDataSource>().setQuietSaveEnabled(!optOut)
                koin.get<LogdatePreferencesDataSource>().setShouldHideOnboarding(true)
                val repository = koin.get<EntryDraftRepository>()
                repository
                    .getDrafts()
                    .first()
                    .filter { it.quietSave != null }
                    .forEach { repository.acknowledgeQuietSave(it.id) }
                val recorder = koin.get<AudioRecordingManager>()
                val blockId = Uuid.random()
                val now = Clock.System.now()
                val content = "Quiet Save acceptance ${blockId.toString().take(8)}"
                val text = JournalNote.Text(content = content, creationTimestamp = now, lastUpdated = now)
                val draftId =
                    repository.createDraft(
                        Uuid.random(),
                        listOf(text),
                        listOf(
                            PendingMediaRecord(
                                blockId,
                                PendingMediaType.AUDIO,
                                now,
                                timeZoneId = TimeZone.currentSystemDefault().id,
                                position = 1,
                            ),
                        ),
                    )
                val recordingStartedAt = SystemClock.elapsedRealtime()
                assertTrue(recorder.startRecording(blockId))
                progress("recording started")
                val confirmedAt = SystemClock.elapsedRealtime()
                InstrumentationRegistry.getInstrumentation().sendStatus(
                    2,
                    Bundle().apply { putString("stream", "QUIET_SAVE_RECORDING_STARTED\n") },
                )
                val active =
                    repository
                        .getDraft(draftId)
                        .first()
                        .getOrThrow()
                        .pendingMedia
                        .single()
                assertNotNull(active.filePath)
                durationEvidence =
                    QuietSaveDurationEvidence(
                        File(checkNotNull(active.filePath)),
                        recordingStartedAt,
                        if (injectEncoderBackpressure) "encoder-backpressure" else "quiet-recording",
                    )
                if (injectEncoderBackpressure &&
                    !optOut
                ) {
                    encoderBackpressure = QuietSaveEncoderBackpressure(confirmedAt)
                }
                if (!optOut) {
                    val draftIntent =
                        Intent(context, EditorActivity::class.java)
                            .putExtra("app.logdate.extra.HANDOFF_DRAFT_ID", draftId.toString())
                            .setData(Uri.parse("logdate://quiet-save-active/$draftId"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val draftEditor = ActivityScenario.launch<EditorActivity>(draftIntent)
                    val editor = CompletableDeferred<EntryEditorViewModel>()
                    draftEditor.onActivity { editor.complete(it.getViewModel<EntryEditorViewModel>()) }
                    val loaded =
                        withTimeoutOrNull(15_000) {
                            editor.await().editorState.first { state ->
                                state.draftState == DraftState.Active(draftId) &&
                                    state.blocks.filterIsInstance<TextBlockUiState>().any { it.content == content }
                            }
                        } != null
                    if (!loaded) {
                        device
                            .takeScreenshot(
                                File(context.getExternalFilesDir(null), "quiet-save-active-editor-failure.png"),
                            )
                        device
                            .dumpWindowHierarchy(
                                File(context.getExternalFilesDir(null), "quiet-save-active-editor-failure.xml"),
                            )
                    }
                    assertTrue("The active draft must open before testing editor disposal", loaded)
                    progress("active draft opened in the editor")
                    draftEditor.close()
                    scenario.close()
                    progress("editors closed")
                    delay(500)
                    assertTrue("Closing the editor must leave Quiet Save recording", recorder.isRecording)
                }
                device.pressHome()
                device.sleep()
                progress("screen locked")
                val minimumDuration =
                    InstrumentationRegistry
                        .getArguments()
                        .getString(
                            "logdate.quietSaveMinimumDurationMs",
                        )?.toLongOrNull()
                        ?.coerceAtLeast(119_000L)
                        ?: 119_000L
                if (optOut) {
                    delay(125_000)
                    assertTrue("Opt-out must keep recording after two minutes of quiet", recorder.isRecording)
                    assertNotNull(recorder.stopRecording())
                    val manualDraft = repository.getDraft(draftId).first().getOrThrow()
                    assertTrue(manualDraft.quietSave == null)
                    assertEquals(1, manualDraft.notes.filterIsInstance<JournalNote.Audio>().size)
                    assertTrue(manualDraft.pendingMedia.isEmpty())
                    return@runBlocking
                }
                val saved =
                    withTimeout(minimumDuration + 60_000) {
                        repository.getDraft(draftId).first { it.getOrNull()?.quietSave != null }.getOrThrow()
                    }
                progress("Quiet Save saved the draft")
                assertFalse(recorder.isRecording)
                val retainedText = saved.notes.first() as JournalNote.Text
                assertEquals(text.copy(lastUpdated = retainedText.lastUpdated), retainedText)
                assertTrue(saved.pendingMedia.isEmpty())
                val audio = saved.notes.filterIsInstance<JournalNote.Audio>().single()
                assertEquals(blockId, audio.uid)
                assertTrue(File(audio.mediaRef).length() > 0)
                val retainedDuration = koin.get<AudioDurationResolver>().resolveDurationMs(audio.mediaRef) ?: 0
                val evidence = durationEvidence.verify(File(audio.mediaRef), retainedDuration)
                encoderBackpressure?.assertApplied()
                assertTrue(
                    "Native capture retained ${retainedDuration}ms; expected at least ${minimumDuration}ms. $evidence",
                    retainedDuration >= minimumDuration,
                )
                if (!expectNotification) {
                    assertTrue(
                        context.getSystemService(NotificationManager::class.java).activeNotifications.none {
                            it.tag ==
                                draftId.toString()
                        },
                    )
                    assertFalse(saved.quietSave!!.acknowledged)
                    return@runBlocking
                }
                val notification =
                    withTimeout(5_000) {
                        val notifications = context.getSystemService(NotificationManager::class.java)
                        while (notifications.activeNotifications.none { it.tag == draftId.toString() }) delay(100)
                        notifications.activeNotifications.first { it.tag == draftId.toString() }
                    }
                assertNotNull(notification)
                assertEquals("Quiet Save", notification!!.notification.extras.getString("android.title"))
                val journey =
                    QuietSaveJourneyEvidence(
                        device,
                        if (injectEncoderBackpressure) "encoder-backpressure" else "quiet-recording",
                    ) {
                        repository
                            .getDraft(draftId)
                            .first()
                            .getOrNull()
                            ?.quietSave
                    }
                device.wakeUp()
                device.openNotification()
                val target = device.wait(Until.findObject(By.text("Quiet Save")), 10_000)
                assertNotNull(target)
                device.waitForIdle()
                journey.capture("notification")
                target!!.click()
                assertTrue(device.wait(Until.hasObject(By.text(content)), 15_000))
                device.waitForIdle()
                journey.capture("draft-opened")
                // Back keeps the reopened draft and returns to the Home underneath it, which shows the
                // return message once and acknowledges it there.
                // Hosted emulators can take many seconds to draw Home again after the editor, so the
                // message gets a generous window. The journey records when it appeared, and captures the
                // screen at the moment the draft became acknowledged, which is when Home's message host
                // took the message: if that screen shows no message, it went to a host nobody sees.
                val backPressedAt = SystemClock.elapsedRealtime()
                device.pressBack()
                var acknowledgement: UiObject2? = null
                var acknowledgedAt: Long? = null
                while (acknowledgement == null &&
                    SystemClock.elapsedRealtime() - backPressedAt < RETURN_MESSAGE_TIMEOUT_MS
                ) {
                    acknowledgement = device.findObject(By.text(QUIET_SAVE_RETURN))
                    if (acknowledgedAt == null &&
                        repository
                            .getDraft(draftId)
                            .first()
                            .getOrNull()
                            ?.quietSave
                            ?.acknowledged == true
                    ) {
                        acknowledgedAt = SystemClock.elapsedRealtime() - backPressedAt
                        journey.capture("acknowledged-at-${acknowledgedAt}ms")
                        acknowledgement = acknowledgement ?: device.findObject(By.text(QUIET_SAVE_RETURN))
                    }
                    if (acknowledgement == null) delay(RETURN_MESSAGE_POLL_MS)
                }
                journey.note(
                    "return message after ${SystemClock.elapsedRealtime() - backPressedAt}ms: ${acknowledgement != null}; " +
                        "acknowledged after ${acknowledgedAt}ms",
                )
                journey.capture(if (acknowledgement == null) "home-without-acknowledgement" else "acknowledgement")
                assertFalse(
                    "Back from the reopened draft must keep it rather than ask to discard it",
                    device.hasObject(By.text("Discard changes?")),
                )
                assertNotNull("Home must acknowledge the saved recording", acknowledgement)
                device.findObject(By.text("Open draft")).click()
                assertTrue(device.wait(Until.hasObject(By.text(content)), 15_000))
                assertTrue(
                    repository
                        .getDraft(draftId)
                        .first()
                        .getOrThrow()
                        .quietSave!!
                        .acknowledged,
                )
                device.pressBack()
                assertFalse(
                    "Home acknowledges a saved recording only once",
                    device.wait(Until.hasObject(By.text(QUIET_SAVE_RETURN)), REPEAT_MESSAGE_WINDOW_MS),
                )
                journey.capture("home-after-acknowledgement")
                File(audio.mediaRef)
                    .copyTo(File(context.getExternalFilesDir(null), "quiet-save-recording.m4a"), overwrite = true)
            } finally {
                encoderBackpressure?.close()
                durationEvidence?.close()
                device.wakeUp()
                scenario.close()
            }
        }

    /**
     * Screenshots, window hierarchies and the saved draft's Quiet Save result at each step of the
     * return journey, kept with the managed device's test output so a failure shows where it stopped.
     */
    private class QuietSaveJourneyEvidence(
        private val device: UiDevice,
        scenarioName: String,
        private val outcome: suspend () -> Any?,
    ) {
        private val output =
            File(
                checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")),
                "$scenarioName/journey",
            ).apply { mkdirs() }
        private val log = File(output, "journey.txt")

        suspend fun capture(step: String) {
            device.takeScreenshot(File(output, "$step.png"))
            runCatching { device.dumpWindowHierarchy(File(output, "$step.xml")) }
            note("$step: quietSave=${outcome()}")
        }

        fun note(line: String) {
            Log.i("QuietSaveJourney", line)
            log.appendText("$line\n")
        }
    }

    private fun progress(step: String) {
        Log.i("QuietSaveProgress", step)
    }

    private companion object {
        /**
         * Home's return message. Its wording follows the time of day the recording was saved (bedtime,
         * the next morning, another day, or plain), so the test accepts every variant.
         */
        val QUIET_SAVE_RETURN: Pattern = Pattern.compile(".*Quiet Save saved your recording.*")

        /** How long Back to Home may take to show the return message on a hosted emulator. */
        const val RETURN_MESSAGE_TIMEOUT_MS = 45_000L

        /** How often the journey looks for the return message and the draft's acknowledgement. */
        const val RETURN_MESSAGE_POLL_MS = 250L

        /** Long enough for a slow Home to show the message again if it had not been acknowledged. */
        const val REPEAT_MESSAGE_WINDOW_MS = 20_000L
    }
}
