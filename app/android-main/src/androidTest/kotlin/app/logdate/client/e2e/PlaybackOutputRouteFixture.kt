package app.logdate.client.e2e

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.media.device.MediaDeviceCategory
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.media.device.MediaDeviceUiState
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.client.text.toUiText
import app.logdate.ui.media.MediaDeviceSelectorTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.rules.ExternalResource
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Gives playback surfaces a phone speaker and connected headphones to choose between, in place of
 * whatever outputs the device under test happens to have.
 *
 * Playback surfaces offer an output choice only when there is one: the editor's completed
 * recording hides its output chip while the speaker is the only output, and a route LogDate can
 * switch itself lists its devices instead of sending people to Android's output switcher. A bare
 * Managed Device has only its speaker, so these tests supply the second output themselves. The
 * original binding comes back after each test.
 */
internal class PlaybackOutputRouteRule : ExternalResource() {
    val routes = TwoPlaybackOutputs()
    private var original: AudioRouteRepository? = null

    override fun before() {
        startKoinIfAppHasNot(ApplicationProvider.getApplicationContext())
        original = GlobalContext.get().get<AudioRouteRepository>()
        loadKoinModules(module { single<AudioRouteRepository> { routes } })
    }

    override fun after() {
        val restored = original ?: return
        loadKoinModules(module { single<AudioRouteRepository> { restored } })
    }
}

internal class TwoPlaybackOutputs : AudioRouteRepository {
    override val inputDevices: StateFlow<MediaDeviceSelectionUiState> =
        MutableStateFlow(systemControlledSelection(MediaDeviceKind.AUDIO_INPUT))

    private val outputs = MutableStateFlow(outputSelection(PHONE_SPEAKER_ID))
    override val outputDevices: StateFlow<MediaDeviceSelectionUiState> = outputs.asStateFlow()

    override fun selectInputDevice(deviceId: String) = Unit

    override fun selectOutputDevice(deviceId: String) {
        outputs.value = outputSelection(deviceId)
    }

    private fun outputSelection(selectedDeviceId: String) =
        MediaDeviceSelectionUiState(
            kind = MediaDeviceKind.AUDIO_OUTPUT,
            devices =
                listOf(
                    MediaDeviceUiState(
                        id = PHONE_SPEAKER_ID,
                        label = "This phone".toUiText(),
                        kind = MediaDeviceKind.AUDIO_OUTPUT,
                        category = MediaDeviceCategory.BUILT_IN,
                    ),
                    MediaDeviceUiState(
                        id = HEADPHONES_ID,
                        label = "Headphones".toUiText(),
                        kind = MediaDeviceKind.AUDIO_OUTPUT,
                        category = MediaDeviceCategory.WIRED,
                    ),
                ),
            selectedDeviceId = selectedDeviceId,
        )

    companion object {
        const val PHONE_SPEAKER_ID = "acceptance-phone-speaker"
        const val HEADPHONES_ID = "acceptance-headphones"
    }
}

/**
 * Opens the surface's output chip, checks that the sheet lists both outputs with the speaker in
 * use, and moves playback to the headphones, which closes the sheet.
 */
internal fun ComposeTestRule.assertPlaybackMovesToHeadphones(routes: TwoPlaybackOutputs) {
    // A menu or popup already open would take the tap meant for the chip.
    val openPopups = onAllNodes(isPopup()).fetchSemanticsNodes()
    assertTrue(openPopups.isEmpty(), "A popup was already open before the output chip was tapped: $openPopups")
    onAllNodesWithTag(MediaDeviceSelectorTags.chip(AUDIO_OUTPUT))[0]
        .assertIsDisplayed()
        .assertHasClickAction()
        .performClick()

    // The sheet opens in its own window, which can take a few frames on a slow emulator.
    val sheetOpened =
        runCatching {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag(MediaDeviceSelectorTags.sheet(AUDIO_OUTPUT)).fetchSemanticsNodes().isNotEmpty()
            }
        }.isSuccess
    assertTrue(
        sheetOpened,
        "Tapping the output chip did not open its sheet; popups open now: ${onAllNodes(isPopup()).fetchSemanticsNodes()}",
    )
    onNodeWithTag(MediaDeviceSelectorTags.sheet(AUDIO_OUTPUT)).assertIsDisplayed()
    onNodeWithTag(MediaDeviceSelectorTags.deviceRow(AUDIO_OUTPUT, TwoPlaybackOutputs.PHONE_SPEAKER_ID))
        .assertIsDisplayed()
        .assertIsSelected()
    onNodeWithTag(MediaDeviceSelectorTags.deviceRow(AUDIO_OUTPUT, TwoPlaybackOutputs.HEADPHONES_ID))
        .assertIsDisplayed()
        .assertIsNotSelected()
        .assertHasClickAction()
        .performClick()

    waitForIdle()
    assertEquals(TwoPlaybackOutputs.HEADPHONES_ID, routes.outputDevices.value.selectedDeviceId)
    onNodeWithTag(MediaDeviceSelectorTags.sheet(AUDIO_OUTPUT)).assertDoesNotExist()
}

private const val AUDIO_OUTPUT = "Audio output"
