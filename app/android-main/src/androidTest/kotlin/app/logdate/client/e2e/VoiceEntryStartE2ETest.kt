package app.logdate.client.e2e

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.UiDevice
import app.logdate.client.MainActivity
import app.logdate.client.datastore.EntryStartMode
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.media.audio.AudioRecordingManager
import app.logdate.client.testing.onboarding.DEBUG_SKIP_ONBOARDING_EXTRA
import io.github.aakira.napier.Napier
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.mp.KoinPlatform
import java.io.File

/**
 * Starts a voice recording the way people do, with the real recorder and its foreground service:
 * from Home's new entry, through the editor's Voice choice, and from a voice launch. The recording
 * must start while the editor is open and show as running, and Back must still leave the editor.
 *
 * Runs only through Gradle Managed Devices; never targets an operator device.
 */
@RunWith(AndroidJUnit4::class)
class VoiceEntryStartE2ETest {
    private val createEntry = hasText("Create Entry") or hasContentDescription("Create new entry") or hasContentDescription("Add a memory")

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(AppLogMirror()).around(compose).around(ComposeFailureEvidenceRule(compose))

    @get:Rule val permissions = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test fun voice1() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice2() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice3() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice4() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice5() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice6() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice7() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice8() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice9() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice10() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice11() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice12() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice13() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice14() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice15() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice16() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice17() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice18() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice19() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test fun voice20() = voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves()

    @Test
    fun voiceChosenInANewEntryStartsRecordingWhileTheEditorIsOpenAndBackStillLeaves() {
        val preferences = KoinPlatform.getKoin().get<LogdatePreferencesDataSource>()
        runBlocking { preferences.setEntryStartMode(EntryStartMode.TEXT) }
        val launch =
            Intent(context, MainActivity::class.java).apply {
                putExtra(DEBUG_SKIP_ONBOARDING_EXTRA, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        ActivityScenario.launch<MainActivity>(launch).use {
            val manager = KoinPlatform.getKoin().get<AudioRecordingManager>()
            compose.waitUntil(30_000) { compose.onAllNodes(createEntry and isEnabled()).onFirst().isDisplayed() }
            Napier.i(
                "VoiceEntryStart: tapping create at ${compose.onAllNodes(
                    createEntry and isEnabled(),
                ).onFirst().fetchSemanticsNode().boundsInRoot}",
            )
            compose.onAllNodes(createEntry and isEnabled()).onFirst().performClick()
            Napier.i("VoiceEntryStart: tapped create")
            try {
                compose.waitUntil(15_000) { compose.onNode(hasTestTag("editor_text_input")).isDisplayed() }
            } catch (failure: Throwable) {
                throw AssertionError("SCREEN ${screen()}", failure)
            }
            val voice = hasContentDescription("Voice") and isEnabled()
            compose.waitUntil(15_000) { compose.onAllNodes(voice).onFirst().isDisplayed() }
            capture("dock-before-voice")
            compose.onAllNodes(voice).onFirst().performClick()
            compose.waitUntil(15_000) { startButtonShown() || finishShown() }
            capture("voice-chosen")
            // The button shows before it takes taps, and a tap before then is ignored.
            compose.waitUntil(15_000) { startButtonReady() || finishShown() }
            if (startButtonReady()) compose.onNode(hasTestTag("audio_record_start_button")).performClick()
            val tapped = SystemClock.elapsedRealtime()
            awaitVisibleRecording(manager, "dock")
            Napier.i("VoiceEntryStart: dock recording visible after ${SystemClock.elapsedRealtime() - tapped} ms")
            capture("dock-recording")

            compose.onNode(hasText("Finish")).performClick()
            compose.waitUntil(30_000) { !manager.isRecording && !manager.isStartingRecording }
            compose.waitUntil(15_000) { compose.onNode(hasTestTag("audio_block_duration")).isDisplayed() }
            capture("dock-finished")
            assertBackLeavesTheEditor("dock")
        }
    }

    @Test
    fun voiceLaunchStartsRecordingWithoutLeavingTheEditorAndBackStillLeaves() {
        val launch =
            Intent(context, MainActivity::class.java).apply {
                action = app.logdate.client.capture.ACTION_CAPTURE
                putExtra(app.logdate.client.capture.EXTRA_CAPTURE_MODE, "voice")
                putExtra(DEBUG_SKIP_ONBOARDING_EXTRA, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        ActivityScenario.launch<MainActivity>(launch).use {
            val manager = KoinPlatform.getKoin().get<AudioRecordingManager>()
            val opened = SystemClock.elapsedRealtime()
            awaitVisibleRecording(manager, "launch")
            Napier.i("VoiceEntryStart: launch recording visible after ${SystemClock.elapsedRealtime() - opened} ms")
            capture("launch-recording")
            assertBackLeavesTheEditor("launch")
        }
    }

    /** The recorder runs and the editor shows it running, together, without leaving the editor. */
    private fun awaitVisibleRecording(
        manager: AudioRecordingManager,
        scenario: String,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < deadline) {
            compose.waitForIdle()
            if (manager.isRecording && finishShown()) return
            SystemClock.sleep(250)
        }
        capture("$scenario-recording-never-shown")
        throw AssertionError(
            "The recording did not start and show as running within 20 s: recorder recording=${manager.isRecording}, " +
                "starting=${manager.isStartingRecording}, target=${manager.currentRecordingTargetNoteId}, " +
                "finish shown=${finishShown()}, start button shown=${startButtonShown()}, " +
                "error shown=${compose.onNode(hasTestTag("audio_record_error")).isDisplayed()}",
        )
    }

    /** Back reaches Home, possibly through the editor's own steps and its exit question. */
    private fun assertBackLeavesTheEditor(scenario: String) {
        repeat(4) { press ->
            if (homeShown()) return
            if (compose.onNode(hasTestTag("exit_dialog_discard")).isDisplayed()) {
                compose.onNode(hasTestTag("exit_dialog_discard")).performClick()
                // Discard keeps the question up, actions disabled, while the recording stops.
                compose.waitUntil(15_000) { homeShown() }
                return
            } else {
                Napier.i("VoiceEntryStart: pressing Back $press")
                device.pressBack()
            }
            val reacted =
                runCatching {
                    compose.waitUntil(5_000) { homeShown() || compose.onNode(hasTestTag("exit_dialog_discard")).isDisplayed() }
                }.isSuccess
            capture("$scenario-back-$press")
            Napier.i("VoiceEntryStart: press $press reacted=$reacted")
            if (!reacted && press >= 2) {
                throw AssertionError("Back did not leave the editor after ${press + 1} presses ($scenario) SCREEN ${screen()}")
            }
        }
        compose.waitUntil(15_000) { homeShown() }
    }

    private fun screen(): String {
        val shown =
            runCatching {
                compose
                    .onAllNodes(
                        androidx.compose.ui.test
                            .SemanticsMatcher("any") { true },
                    ).fetchSemanticsNodes()
                    .mapNotNull { node ->
                        node.config
                            .filter { it.key.name in setOf("Text", "ContentDescription", "TestTag", "Disabled") }
                            .joinToString(",") { "${it.key.name}=${it.value}" }
                            .takeIf(String::isNotEmpty)
                    }.joinToString(";")
            }.getOrElse { "none: $it" }
        val ime =
            device
                .executeShellCommand("dumpsys input_method")
                .lineSequence()
                .firstOrNull { "mInputShown" in it }
                ?.trim()
        val focus =
            device
                .executeShellCommand("dumpsys window")
                .lineSequence()
                .firstOrNull { "mCurrentFocus" in it }
                ?.trim()
        return "[$ime | $focus | ${shown.take(1100)}] LOG " +
            device
                .executeShellCommand(
                    "logcat -d -t 1500 -v time",
                ).lineSequence()
                .filter { line ->
                    "TAPTRACE" in line || "VoiceEntryStart" in line || "Input" in line || "ActivityTaskManager" in line ||
                        "LogDateAppLog" in line
                }.filterNot { "Wearable" in it || "  at " in it || "\tat " in it }
                .toList()
                .takeLast(60)
                .joinToString(" ## ") { it.take(260) }
                .take(7000)
    }

    private fun homeShown(): Boolean = compose.onAllNodes(createEntry).onFirst().isDisplayed()

    private fun startButtonReady(): Boolean =
        compose.onAllNodes(hasTestTag("audio_record_start_button") and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    private fun startButtonShown(): Boolean = compose.onNode(hasTestTag("audio_record_start_button")).isDisplayed()

    private fun finishShown(): Boolean = compose.onNode(hasText("Finish")).isDisplayed()

    private fun capture(name: String) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val destination = File(directory, "voice-entry-start/$name.png")
        destination.parentFile?.mkdirs()
        device.takeScreenshot(destination)
    }
}
