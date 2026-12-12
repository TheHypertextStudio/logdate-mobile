package app.logdate.client.bubble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.media.audio.AudioRecordingManager
import app.logdate.client.notifications.ACTION_FLOAT_RECORDER
import app.logdate.client.notifications.RecordingBubbleSwitch
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.koin.core.context.GlobalContext

/**
 * Receives the recording notification's Float action and floats the whole entry being recorded:
 * the recording keeps going in the entry bubble, beside the rest of the entry.
 */
class FloatRecorderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_FLOAT_RECORDER) return
        val koin = GlobalContext.getOrNull()
        if (koin == null) {
            Napier.w("Koin context was not initialized; skipping float recorder action.")
            return
        }
        val recorder = koin.getOrNull<AudioRecordingManager>() ?: return
        val bubbles = koin.getOrNull<NewEntryBubbleNotifier>() ?: return
        if (!recorder.isRecording && !recorder.isStartingRecording) return
        // A null draft still opens the running recording's entry: the editor adopts it.
        bubbles.float(recorder.currentRecordingDraftId)
    }
}

/** The [RecordingBubbleSwitch] the app provides: on while the RECORDING_BUBBLE feature flag is on. */
class FlagRecordingBubbleSwitch(
    flags: FeatureFlagStore,
    scope: CoroutineScope,
) : RecordingBubbleSwitch {
    private val state: StateFlow<Boolean> =
        flags
            .observe(FeatureFlag.RECORDING_BUBBLE)
            .stateIn(scope, SharingStarted.Eagerly, FeatureFlag.RECORDING_BUBBLE.defaultEnabled)

    override val enabled: Boolean get() = state.value
}
