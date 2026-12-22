@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.client.datastore.SessionStorage
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.sync.DefaultSyncManager
import app.logdate.client.sync.SyncManager
import app.logdate.client.sync.conflict.SyncConflictRecord
import app.logdate.feature.core.feedback.FeedbackSheet
import app.logdate.feature.core.feedback.FeedbackTopic
import app.logdate.feature.journals.ui.detail.VideoNoteViewerContent
import app.logdate.shared.model.textContent
import app.logdate.ui.audio.LocalAudioPlaybackState
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.sync_recovery_empty
import logdate.client.feature.core.generated.resources.sync_recovery_error
import logdate.client.feature.core.generated.resources.sync_recovery_explanation
import logdate.client.feature.core.generated.resources.sync_recovery_media
import logdate.client.feature.core.generated.resources.sync_recovery_pause
import logdate.client.feature.core.generated.resources.sync_recovery_play
import logdate.client.feature.core.generated.resources.sync_recovery_retry
import logdate.client.feature.core.generated.resources.sync_recovery_save
import logdate.client.feature.core.generated.resources.sync_recovery_saved
import logdate.client.feature.core.generated.resources.sync_recovery_saving
import logdate.client.feature.core.generated.resources.sync_recovery_title
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun DeletionRecoveryScreen(
    onBack: () -> Unit,
    manager: DefaultSyncManager = koinInject(),
    syncManager: SyncManager = koinInject(),
    sessions: SessionStorage = koinInject(),
) {
    var records by remember { mutableStateOf<List<SyncConflictRecord>>(emptyList()) }
    var earlierIssues by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var savingId by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val feedback = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val issues by remember(syncManager) { syncManager.observeDeadLetters() }.collectAsState(emptyList())
    var showFeedback by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sessions, refresh) {
        sessions.getSessionFlow().collect {
            records = emptyList()
            earlierIssues = 0
            loading = true
            try {
                val review = manager.deletionRecovery.review()
                records = review.edits
                earlierIssues = review.earlierIssues
                error = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Napier.w("Could not read saved edits")
                error = true
            } finally {
                loading = false
            }
        }
    }
    DeletionRecoveryContent(records, savingId, error, loading, onBack, { id ->
        if (savingId == null) {
            scope.launch {
                savingId = id
                try {
                    check(manager.deletionRecovery.saveAsNew(id) != null)
                    syncManager.sync(startNow = true)
                    refresh++
                    scope.launch { feedback.showSnackbar(getString(Res.string.sync_recovery_saved)) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Napier.w("Could not recover a saved edit")
                    error = true
                } finally {
                    savingId = null
                }
            }
        }
    }, { refresh++ }, issues = issues, earlierIssues = earlierIssues, feedback = feedback, onRetryIssue = { id ->
        scope.launch {
            try {
                if (manager.retryDeadLetterIfCurrent(id)) syncManager.sync(startNow = true)
                refresh++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Napier.w("Could not retry a retained upload")
                error = true
            }
        }
    }, onContactSupport = { showFeedback = true })
    if (showFeedback) {
        FeedbackSheet(topic = FeedbackTopic.SYNC_REVIEW, onDismiss = { showFeedback = false })
    }
}

@Composable
fun DeletionRecoveryContent(
    records: List<SyncConflictRecord>,
    savingId: String?,
    error: Boolean,
    loading: Boolean,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    onRetry: () -> Unit,
    issues: List<app.logdate.client.sync.metadata.SyncDeadLetterRecord> = emptyList(),
    onRetryIssue: (String) -> Unit = {},
    feedback: SnackbarHostState? = null,
    earlierIssues: Int = 0,
    onContactSupport: (() -> Unit)? = null,
) {
    SettingsScaffold(title = stringResource(Res.string.sync_recovery_title), onBack = onBack, snackbarHostState = feedback) {
        if (earlierIssues > 0) item { EarlierSyncIssues(earlierIssues) }
        if (records.any { it.deletedEdit != null }) {
            item {
                Text(
                    stringResource(Res.string.sync_recovery_explanation),
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        if (loading) item { LoadingIndicator(Modifier.loadingDescription()) }
        if (error) {
            item {
                Column(modifier = Modifier.padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(stringResource(Res.string.sync_recovery_error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(Res.string.sync_recovery_retry)) }
                }
            }
        }
        if (!loading && !error && records.isEmpty() && issues.isEmpty() && earlierIssues == 0) {
            item { Text(stringResource(Res.string.sync_recovery_empty), modifier = Modifier.padding(horizontal = Spacing.lg)) }
        }
        records.forEachIndexed { index, record ->
            val audioPair = record.audioVersions
            if (audioPair != null) {
                item(key = "${record.id}:$index:audio-versions") { SavedWritingVersions(audioPair) }
                return@forEachIndexed
            }
            val pair = record.textVersions
            if (pair != null) {
                item(key = "${record.id}:$index:versions") { SavedWritingVersions(pair) }
                return@forEachIndexed
            }
            val edit = record.deletedEdit
            item(key = "${record.id}:$index:summary") {
                Column(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
                ) {
                    Presence(value = edit?.journal) { journal ->
                        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                            Text(journal.title, style = MaterialTheme.typography.titleLarge)
                            Presence(value = journal.description.takeIf { it.isNotBlank() }) { description -> Text(description) }
                        }
                    }
                    Presence(value = edit?.draft?.textContent()?.takeIf { it.isNotBlank() }) { text ->
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                    }
                    ContentSwap(targetState = record.recovered, label = "SavedEditRecovered") { recovered ->
                        if (recovered) {
                            Text(stringResource(Res.string.sync_recovery_saved), color = MaterialTheme.colorScheme.primary)
                        } else {
                            Button(onClick = { onSave(record.id) }, enabled = savingId == null, shapes = ButtonDefaults.shapes()) {
                                Text(
                                    stringResource(
                                        if (savingId ==
                                            record.id
                                        ) {
                                            Res.string.sync_recovery_saving
                                        } else {
                                            Res.string.sync_recovery_save
                                        },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            val preview =
                listOfNotNull(edit?.note) + edit?.notes.orEmpty() +
                    edit?.draft?.blocks.orEmpty().mapNotNull { block ->
                        when (block) {
                            is app.logdate.shared.model.SerializableHandwritingBlock -> {
                                JournalNote.Handwriting(
                                    uid = block.id,
                                    creationTimestamp = block.timestamp,
                                    lastUpdated = block.timestamp,
                                    document = block.document,
                                )
                            }

                            is app.logdate.shared.model.SerializableImageBlock -> {
                                block.uri?.let {
                                    JournalNote.Image(
                                        block.id,
                                        block.timestamp,
                                        block.timestamp,
                                        it,
                                        block.caption,
                                        altText = block.altText,
                                    )
                                }
                            }

                            is app.logdate.shared.model.SerializableCameraBlock -> {
                                block.uri?.let {
                                    JournalNote.Image(
                                        block.id,
                                        block.timestamp,
                                        block.timestamp,
                                        it,
                                    )
                                }
                            }

                            is app.logdate.shared.model.SerializableVideoBlock -> {
                                block.uri?.let {
                                    JournalNote.Video(
                                        block.id,
                                        block.timestamp,
                                        block.timestamp,
                                        it,
                                        block.caption,
                                        altText = block.altText,
                                    )
                                }
                            }

                            is app.logdate.shared.model.SerializableAudioBlock -> {
                                block.uri?.let {
                                    JournalNote.Audio(
                                        it,
                                        block.duration,
                                        block.id,
                                        block.timestamp,
                                        block.timestamp,
                                        transcription = block.transcription.orEmpty(),
                                    )
                                }
                            }

                            else -> {
                                null
                            }
                        }
                    }
            items(preview, key = { "${record.id}:$index:${it.uid}" }) { RecoveryNotePreview(it) }
            item(key = "${record.id}:$index:end") { HorizontalDivider() }
        }
        items(issues, key = { "issue:${it.id}" }) { issue ->
            SyncRetryIssueRow(issue, onRetryIssue)
        }
        val needsHelp = error || records.any { it.deletedEdit != null && !it.recovered } || issues.isNotEmpty() || earlierIssues > 0
        if (onContactSupport != null && !loading && needsHelp) {
            item(key = "contact-support") { SyncContactSupport(onContactSupport) }
        }
    }
}

@Composable
private fun RecoveryAudio(note: JournalNote.Audio) {
    val playback = LocalAudioPlaybackState.current
    var startedHere by remember(note.uid) { mutableStateOf(false) }
    DisposableEffect(note.uid) { onDispose { if (startedHere) playback.stop() } }
    val playing = playback.currentlyPlayingId == note.uid && playback.isPlaying
    TextButton(
        onClick = {
            startedHere = true
            if (playing) playback.pause() else playback.play(note.uid, note.mediaRef, null)
        },
        shapes = ButtonDefaults.shapes(),
    ) { Text(stringResource(if (playing) Res.string.sync_recovery_pause else Res.string.sync_recovery_play)) }
}

@Composable
private fun RecoveryNotePreview(note: JournalNote) {
    Column(modifier = Modifier.padding(horizontal = Spacing.lg), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        ContentSwap(targetState = note, contentKey = { it::class }, label = "RecoveryNotePreview") { shown ->
            when (shown) {
                is JournalNote.Handwriting -> {
                    HandwritingPreview(
                        document = shown.document,
                        modifier = Modifier.fillMaxWidth().height(240.dp),
                        unreadable = shown.unreadableContent != null,
                    )
                }

                is JournalNote.Text -> {
                    Text(shown.content, style = MaterialTheme.typography.bodyLarge)
                }

                is JournalNote.Image -> {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        var loaded by remember(shown.mediaRef) { mutableStateOf(false) }
                        AsyncImage(
                            shown.mediaRef,
                            stringResource(Res.string.sync_recovery_media),
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp, max = 320.dp)
                                .testTag(if (loaded) "saved-edit-image-ready" else "saved-edit-image-loading"),
                            onSuccess = { loaded = true },
                        )
                        RecoveryCaption(shown.caption)
                    }
                }

                is JournalNote.Video -> {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        VideoNoteViewerContent(shown.mediaRef, Modifier.heightIn(max = 320.dp))
                        RecoveryCaption(shown.caption)
                    }
                }

                is JournalNote.Audio -> {
                    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                        RecoveryAudio(shown)
                        RecoveryCaption(shown.caption)
                        val transcript = shown.transcript?.plainText ?: shown.transcription
                        Presence(value = transcript.takeIf { it.isNotBlank() }) { text -> Text(text) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryCaption(caption: String) {
    Presence(value = caption.takeIf { it.isNotBlank() }) { text -> Text(text) }
}
