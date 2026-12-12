package app.logdate.feature.core.feedback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.sync.diagnostics.DiagnosticReportBundle
import app.logdate.client.sync.diagnostics.DiagnosticReportBundles
import app.logdate.client.sync.diagnostics.SyncDiagnosticRecorder
import app.logdate.shared.model.diagnostics.DiagnosticContext
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FeedbackUiState(
    val details: FeedbackDetails,
    val canAttachDiagnostics: Boolean,
    /** Off until the person turns it on for this message. */
    val includeDiagnostics: Boolean = false,
    /** The summary of the exact report that will be attached, once it is ready. */
    val diagnosticsPreview: String? = null,
    val sending: Boolean = false,
    val delivery: FeedbackDelivery? = null,
)

class FeedbackViewModel(
    private val context: DiagnosticContext,
    private val recorder: SyncDiagnosticRecorder,
    private val composer: FeedbackComposer,
) : ViewModel() {
    private val initial =
        FeedbackUiState(
            details = FeedbackMessages.details(context, composer.deviceName),
            canAttachDiagnostics = composer.canAttachDiagnostics,
        )
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<FeedbackUiState> = _state.asStateFlow()

    /** The previewed report is the one attached, so the preview shows exactly what is sent. */
    private var report: DiagnosticReportBundle? = null
    private var reportJob: Job? = null
    private var sendJob: Job? = null

    fun setIncludeDiagnostics(include: Boolean) {
        val allowed = include && _state.value.canAttachDiagnostics
        _state.update { it.copy(includeDiagnostics = allowed, delivery = null) }
        if (allowed && report == null && reportJob?.isActive != true) prepareReport()
    }

    private fun prepareReport() {
        reportJob =
            viewModelScope.launch {
                try {
                    val prepared = DiagnosticReportBundles.prepare(recorder.report())
                    report = prepared
                    _state.update { it.copy(diagnosticsPreview = prepared.summary) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Napier.w("Could not prepare the diagnostic report")
                    _state.update { it.copy(delivery = FeedbackDelivery.REPORT_FAILED) }
                }
            }
    }

    /** Opens the mail app once; repeated taps while it opens are ignored. */
    fun send(
        topic: FeedbackTopic,
        prompt: String,
    ) {
        val current = _state.value
        if (current.sending) return
        _state.value = current.copy(sending = true, delivery = null)
        sendJob =
            viewModelScope.launch {
                val delivery =
                    try {
                        val attach = current.includeDiagnostics && current.canAttachDiagnostics
                        val bundle =
                            if (attach) {
                                reportJob?.join()
                                report ?: DiagnosticReportBundles.prepare(recorder.report()).also { report = it }
                            } else {
                                null
                            }
                        val message =
                            FeedbackMessages.compose(topic, context, composer.deviceName, bundle != null, prompt)
                        composer.open(message, bundle)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Napier.w("Could not prepare the feedback email")
                        if (current.includeDiagnostics) FeedbackDelivery.REPORT_FAILED else FeedbackDelivery.FAILED
                    }
                _state.update { it.copy(sending = false, delivery = delivery) }
            }
    }

    /** Shows the support address when the support page could not open either. */
    fun supportPageUnavailable() {
        _state.update { it.copy(delivery = FeedbackDelivery.FAILED) }
    }

    /** Forgets this message: a closed sheet never opens mail afterwards, and reopens fresh. */
    fun reset() {
        sendJob?.cancel()
        reportJob?.cancel()
        sendJob = null
        reportJob = null
        report = null
        _state.value = initial
    }
}
