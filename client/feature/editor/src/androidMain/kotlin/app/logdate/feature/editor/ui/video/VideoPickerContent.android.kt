@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.video

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.client.media.AndroidManagedMediaDiscarder
import app.logdate.client.media.AndroidManagedMediaImportSource
import app.logdate.client.media.ManagedMediaImporter
import app.logdate.client.media.ManagedMediaPublicationCustody
import app.logdate.client.media.MediaManager
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.playableUri
import app.logdate.feature.editor.ui.media.ManagedMediaSelectionController
import app.logdate.feature.editor.ui.media.ManagedMediaSelectionState
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import coil3.compose.AsyncImage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_video_to_your_entry
import logdate.client.feature.editor.generated.resources.adding_selected_video
import logdate.client.feature.editor.generated.resources.choose_another_video
import logdate.client.feature.editor.generated.resources.choose_from_gallery
import logdate.client.feature.editor.generated.resources.play_video
import logdate.client.feature.editor.generated.resources.selected_video_add_failed
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Android implementation of video picker content.
 * Provides option to select a video from the gallery with proper permission handling.
 */
@Composable
actual fun VideoPickerContent(
    onVideoSelected: (uri: String, durationMs: Long) -> Unit,
    modifier: Modifier,
) {
    @StaticBranch(StaticBranchReason.Inspection)
    if (LocalInspectionMode.current) {
        VideoPickerPreviewContent(modifier = modifier)
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val mediaManager: MediaManager = koinInject()
    val publicationCustody: ManagedMediaPublicationCustody = koinInject()
    val mediaFiles: MediaFileResolver = koinInject()
    val currentOnVideoSelected by rememberUpdatedState(onVideoSelected)
    val managedMediaDiscarder =
        remember(context, mediaManager) { AndroidManagedMediaDiscarder(context.applicationContext, mediaManager) }
    val managedMediaImporter =
        remember(context, mediaManager, managedMediaDiscarder, publicationCustody) {
            ManagedMediaImporter(
                mediaManager = mediaManager,
                source = AndroidManagedMediaImportSource(context.applicationContext),
                discardManagedMedia = managedMediaDiscarder::discard,
                publicationCustody = publicationCustody,
            )
        }
    val selectionController =
        remember(managedMediaImporter, managedMediaDiscarder) {
            ManagedMediaSelectionController(
                importMedia = managedMediaImporter::import,
                discardManagedMedia = managedMediaDiscarder::discard,
            )
        }
    val importState by selectionController.state.collectAsState()

    fun importSelection(sourceUri: String) {
        coroutineScope.launch {
            selectionController.selectPreparedAndTransfer(
                sourceUri = sourceUri,
                prepareManagedMedia = { managedUri ->
                    ManagedVideoSelection(
                        uri = managedUri,
                        durationMs = getVideoDuration(context, Uri.parse(mediaFiles.playableUri(managedUri))),
                    )
                },
                transferOwnership = { selection ->
                    currentOnVideoSelected(selection.uri, selection.durationMs)
                },
            )
        }
    }

    val videoPickerLauncher =
        rememberLauncherForActivityResult(
            // The system photo picker runs in its own process, so it needs no
            // storage permission. This keeps the "browse all" path zero-prompt
            // and only surfaces videos, not arbitrary documents.
            contract = ActivityResultContracts.PickVisualMedia(),
        ) { uri: Uri? ->
            if (uri == null) {
                Napier.d("Android video picker dismissed without a selection")
                coroutineScope.launch { selectionController.cancel() }
            } else {
                Napier.d("Android video selected from manual picker")
                importSelection(uri.toString())
            }
        }

    VideoPickerSurface(
        importState = importState,
        onChooseFromGallery = {
            videoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
            )
        },
        onRetryImport = {
            coroutineScope.launch {
                selectionController.retryPreparedAndTransfer(
                    prepareManagedMedia = { managedUri ->
                        ManagedVideoSelection(
                            uri = managedUri,
                            durationMs = getVideoDuration(context, Uri.parse(mediaFiles.playableUri(managedUri))),
                        )
                    },
                    transferOwnership = { selection ->
                        currentOnVideoSelected(selection.uri, selection.durationMs)
                    },
                )
            }
        },
        modifier = modifier,
    )
}

internal data class ManagedVideoSelection(
    val uri: String,
    val durationMs: Long,
)

@Composable
fun VideoPickerPreviewContent(
    importState: ManagedMediaSelectionState = ManagedMediaSelectionState.Idle,
    modifier: Modifier = Modifier,
) {
    VideoPickerSurface(
        importState = importState,
        onChooseFromGallery = {},
        onRetryImport = {},
        modifier = modifier,
    )
}

@Composable
private fun VideoPickerSurface(
    importState: ManagedMediaSelectionState,
    onChooseFromGallery: () -> Unit,
    onRetryImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        VideoPickerCard(
            importState = importState,
            onChooseFromGallery = onChooseFromGallery,
            onRetryImport = onRetryImport,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun VideoPickerCard(
    importState: ManagedMediaSelectionState,
    onChooseFromGallery: () -> Unit,
    onRetryImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp)
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.VideoLibrary,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(Res.string.add_a_video_to_your_entry),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.headingText(),
            )

            Spacer(modifier = Modifier.height(16.dp))

            ContentSwap(targetState = importState, contentAlignment = Alignment.TopCenter) { state ->
                when (state) {
                    ManagedMediaSelectionState.Idle -> {
                        OutlinedButton(onClick = onChooseFromGallery) {
                            Text(stringResource(Res.string.choose_from_gallery))
                        }
                    }

                    ManagedMediaSelectionState.Importing -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LoadingIndicator(modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(Res.string.adding_selected_video),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    ManagedMediaSelectionState.Failed -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(Res.string.selected_video_add_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = onRetryImport) {
                                Text(stringResource(UiRes.string.common_try_again))
                            }
                            TextButton(onClick = onChooseFromGallery) {
                                Text(stringResource(Res.string.choose_another_video))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PreviewVideoPlayerContent(
    previewThumbnailModel: Any?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .aspectRatio(DEFAULT_VIDEO_ASPECT_RATIO),
    ) {
        @StaticBranch(StaticBranchReason.Inspection)
        if (previewThumbnailModel != null) {
            AsyncImage(
                model = previewThumbnailModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }

        Surface(
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.9f),
            modifier =
                Modifier
                    .size(64.dp)
                    .align(Alignment.Center),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(Res.string.play_video),
                    modifier = Modifier.size(36.dp),
                    tint = Color.Black,
                )
            }
        }

        VideoTopControls(
            outputSelection = previewVideoOutputSelection,
            onDeviceSelected = {},
            pictureInPictureAvailable = true,
            onPictureInPicture = {},
            modifier = Modifier.matchParentSize(),
        )
    }
}

private val previewVideoOutputSelection =
    systemControlledSelection(MediaDeviceKind.AUDIO_OUTPUT)

/**
 * Reads a video's duration in milliseconds via [android.media.MediaMetadataRetriever].
 *
 * [android.media.MediaMetadataRetriever.setDataSource] performs blocking IO and
 * can stall for hundreds of milliseconds — multiple seconds on cloud-backed
 * content URIs — so this is suspending and dispatched to [Dispatchers.IO].
 */
private suspend fun getVideoDuration(
    context: Context,
    uri: Uri,
): Long =
    withContext(Dispatchers.IO) {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val rawDuration =
                retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            val duration = rawDuration?.toLongOrNull()
            checkNotNull(duration?.takeIf { it >= 0L }) {
                "Selected video has unreadable duration metadata"
            }
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                Napier.e("Failed to release MediaMetadataRetriever", e)
            }
        }
    }
