package app.logdate.ui.platform

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import io.github.aakira.napier.Napier
import kotlin.coroutines.cancellation.CancellationException

@Suppress("ktlint:standard:function-naming")
@Composable
actual fun PlatformPredictiveBackHandler(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
) {
    PredictiveBackHandler(enabled = enabled) { flow ->
        // Says whether a Back the person reports as ignored ever reached the app.
        Napier.d("Back reached a predictive back handler")
        try {
            flow.collect { event -> onProgress(event.progress) }
            Napier.d("Back committed")
            onBack()
        } catch (e: CancellationException) {
            Napier.d("Back cancelled")
            onCancel()
        }
    }
}
