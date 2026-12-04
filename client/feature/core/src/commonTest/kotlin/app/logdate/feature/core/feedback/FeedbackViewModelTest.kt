package app.logdate.feature.core.feedback

import app.logdate.client.sync.diagnostics.DiagnosticHistory
import app.logdate.client.sync.diagnostics.DiagnosticReportBundle
import app.logdate.client.sync.diagnostics.DiagnosticStorage
import app.logdate.client.sync.diagnostics.SyncDiagnosticRecorder
import app.logdate.shared.model.diagnostics.DiagnosticContext
import app.logdate.shared.model.diagnostics.DiagnosticOutcome
import app.logdate.shared.model.diagnostics.DiagnosticPhase
import app.logdate.shared.model.diagnostics.DiagnosticPlatform
import app.logdate.shared.model.diagnostics.SyncDiagnosticEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FeedbackViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val context = DiagnosticContext(appVersion = listOf(0, 1, 0), platform = DiagnosticPlatform.ANDROID)

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Storage : DiagnosticStorage {
        var value: String? = null

        override suspend fun read() = value

        override suspend fun write(value: String) {
            this.value = value
        }

        override suspend fun clear() {
            value = null
        }
    }

    private class RecordingComposer(
        override val canAttachDiagnostics: Boolean = true,
        var result: FeedbackDelivery = FeedbackDelivery.EMAIL,
        val gate: CompletableDeferred<Unit>? = null,
    ) : FeedbackComposer {
        override val deviceName = "Google Pixel 9"
        val sent = mutableListOf<Pair<FeedbackMessage, DiagnosticReportBundle?>>()

        override suspend fun open(
            message: FeedbackMessage,
            diagnostics: DiagnosticReportBundle?,
        ): FeedbackDelivery {
            gate?.await()
            sent += message to diagnostics
            return result
        }
    }

    @Test
    fun `diagnostics stay off unless the person turns them on`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            recorder.record(SyncDiagnosticEvent(DiagnosticPhase.FETCH, DiagnosticOutcome.FAILED))
            val composer = RecordingComposer()
            val viewModel = FeedbackViewModel(context, recorder, composer)

            assertFalse(viewModel.state.value.includeDiagnostics)
            viewModel.send(FeedbackTopic.GENERAL, "What happened?")
            runCurrent()

            val (message, bundle) = composer.sent.single()
            assertNull(bundle)
            assertTrue("Diagnostic report: not attached" in message.body)
            assertEquals(FeedbackDelivery.EMAIL, viewModel.state.value.delivery)
        }

    @Test
    fun `turning diagnostics on attaches the redacted report it previewed`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            recorder.record(SyncDiagnosticEvent(DiagnosticPhase.FETCH, DiagnosticOutcome.FAILED))
            val composer = RecordingComposer()
            val viewModel = FeedbackViewModel(context, recorder, composer)

            viewModel.setIncludeDiagnostics(true)
            runCurrent()
            val preview = assertNotNull(viewModel.state.value.diagnosticsPreview)
            viewModel.send(FeedbackTopic.SYNC_REVIEW, "What happened?")
            runCurrent()

            val (message, bundle) = composer.sent.single()
            assertEquals(preview, assertNotNull(bundle).entries.getValue("summary.md"))
            assertTrue("Diagnostic report: attached" in message.body)
            assertTrue("Opened from: Sync review" in message.body)
        }

    @Test
    fun `platforms that cannot attach never claim an attachment`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            val composer = RecordingComposer(canAttachDiagnostics = false)
            val viewModel = FeedbackViewModel(context, recorder, composer)

            viewModel.setIncludeDiagnostics(true)
            viewModel.send(FeedbackTopic.GENERAL, "What happened?")
            runCurrent()

            assertFalse(viewModel.state.value.includeDiagnostics)
            assertNull(composer.sent.single().second)
        }

    @Test
    fun `a second tap while the mail app opens sends nothing more`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            val gate = CompletableDeferred<Unit>()
            val composer = RecordingComposer(gate = gate)
            val viewModel = FeedbackViewModel(context, recorder, composer)

            viewModel.send(FeedbackTopic.GENERAL, "What happened?")
            viewModel.send(FeedbackTopic.GENERAL, "What happened?")
            assertTrue(viewModel.state.value.sending)
            gate.complete(Unit)
            runCurrent()

            assertEquals(1, composer.sent.size)
            assertFalse(viewModel.state.value.sending)
        }

    @Test
    fun `a failed open is reported and reset clears it`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            val composer = RecordingComposer(result = FeedbackDelivery.FAILED)
            val viewModel = FeedbackViewModel(context, recorder, composer)

            viewModel.setIncludeDiagnostics(true)
            viewModel.send(FeedbackTopic.RESTORE_FAILED, "What happened?")
            runCurrent()
            assertEquals(FeedbackDelivery.FAILED, viewModel.state.value.delivery)

            viewModel.reset()
            assertNull(viewModel.state.value.delivery)
            assertFalse(viewModel.state.value.includeDiagnostics)
        }

    @Test
    fun `closing the sheet while mail opens cancels the send`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            val gate = CompletableDeferred<Unit>()
            val composer = RecordingComposer(gate = gate)
            val viewModel = FeedbackViewModel(context, recorder, composer)

            viewModel.send(FeedbackTopic.GENERAL, "What happened?")
            viewModel.reset()
            gate.complete(Unit)
            runCurrent()

            assertTrue(composer.sent.isEmpty())
            assertNull(viewModel.state.value.delivery)
            assertFalse(viewModel.state.value.sending)
        }

    @Test
    fun `reset forgets the previewed report`() =
        runTest {
            val recorder = SyncDiagnosticRecorder(DiagnosticHistory(Storage(), { 1_000L }), backgroundScope)
            val viewModel = FeedbackViewModel(context, recorder, RecordingComposer())

            viewModel.setIncludeDiagnostics(true)
            runCurrent()
            assertNotNull(viewModel.state.value.diagnosticsPreview)
            viewModel.reset()

            assertNull(viewModel.state.value.diagnosticsPreview)
        }
}
