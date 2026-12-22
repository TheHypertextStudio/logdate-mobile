@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.AudioNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.ImageNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.ImageRewindPanelUiState
import app.logdate.feature.rewind.ui.InspectableRewindPanel
import app.logdate.feature.rewind.ui.MediaGroupRewindPanelUiState
import app.logdate.feature.rewind.ui.NarrativeContextRewindPanelUiState
import app.logdate.feature.rewind.ui.PeriodBreakdownRewindPanelUiState
import app.logdate.feature.rewind.ui.TextNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.TopListRewindPanelUiState
import app.logdate.shared.model.Transcript
import app.logdate.ui.common.headingText
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.common.sliderValue
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.PlatformSheet
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_hide_from_story
import logdate.client.feature.rewind.generated.resources.rewind_inspect_memory
import logdate.client.feature.rewind.generated.resources.rewind_inspect_voice_memo
import logdate.client.feature.rewind.generated.resources.rewind_zoom_label
import logdate.client.feature.rewind.generated.resources.rewind_zoom_value
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Inspect sheet revealing full source entry text/media zoom plus reversible hide from the story.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RewindMemoryInspectSheet(
    panel: InspectableRewindPanel,
    onHideSource: (Uuid) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    var zoom by remember(panel) { mutableFloatStateOf(1f) }

    PlatformSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(Res.string.rewind_inspect_memory),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.headingText(),
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Column(
                verticalArrangement = PresenceArrangement.spacedBy(12.dp),
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                ContentSwap(
                    targetState = panel,
                    contentKey = { it::class },
                    modifier = Modifier.fillMaxWidth(),
                ) { shownPanel ->
                    when (shownPanel) {
                        is ImageRewindPanelUiState -> {
                            Column(verticalArrangement = PresenceArrangement.spacedBy(12.dp)) {
                                InspectablePhotoContent(
                                    imageUri = shownPanel.imageUri,
                                    caption = shownPanel.caption,
                                    altText = shownPanel.altText,
                                    isVideo = shownPanel.isVideoFrame,
                                    zoom = zoom,
                                    onZoomChange = { zoom = it },
                                )
                            }
                        }

                        is ImageNoteRewindPanelUiState -> {
                            Column(verticalArrangement = PresenceArrangement.spacedBy(12.dp)) {
                                InspectablePhotoContent(
                                    imageUri = shownPanel.imageUri,
                                    caption = shownPanel.caption,
                                    altText = shownPanel.altText,
                                    zoom = zoom,
                                    onZoomChange = { zoom = it },
                                )
                            }
                        }

                        is MediaGroupRewindPanelUiState -> {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                shownPanel.items.forEach { item ->
                                    Text("${item.dateLabel} — ${item.placeLabel}", style = MaterialTheme.typography.labelMedium)
                                    Text(item.originalBody.ifBlank { item.quote }, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }

                        is TextNoteRewindPanelUiState -> {
                            Text(shownPanel.content, style = MaterialTheme.typography.bodyLarge)
                        }

                        is AudioNoteRewindPanelUiState -> {
                            Text(
                                when (val transcript = shownPanel.transcript) {
                                    is Transcript.Available -> transcript.text
                                    Transcript.Pending -> stringResource(Res.string.rewind_inspect_voice_memo)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }

                        is NarrativeContextRewindPanelUiState -> {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(shownPanel.contextText, style = MaterialTheme.typography.bodyLarge)
                                shownPanel.excerpts.forEach { excerpt ->
                                    Text("${excerpt.dateLabel}: ${excerpt.text}", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        is PeriodBreakdownRewindPanelUiState -> {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                shownPanel.buckets.forEach { bucket ->
                                    Text("${bucket.label}: ${bucket.summary}", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        is TopListRewindPanelUiState -> {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                shownPanel.items.forEach { item ->
                                    Text(
                                        listOf(
                                            item.label,
                                            item.supportingLabel,
                                            item.detail,
                                        ).filter { it.isNotBlank() }.joinToString(" — "),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                TextButton(
                    onClick = {
                        onHideSource(panel.sourceId)
                        onDismiss()
                    },
                ) {
                    Text(
                        text = stringResource(Res.string.rewind_hide_from_story),
                        color = Color(0xFFA85F4E),
                    )
                }
            }
        }
    }
}

@Composable
private fun InspectablePhotoContent(
    imageUri: String,
    caption: String,
    altText: String,
    isVideo: Boolean = false,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(8.dp))) {
        AsyncImage(
            model = imageUri,
            contentDescription = mediaDescription(isVideo = isVideo, altText = altText),
            contentScale = ContentScale.Fit,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .graphicsLayer(scaleX = zoom, scaleY = zoom),
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.rewind_zoom_label), style = MaterialTheme.typography.labelMedium)
        Slider(
            state = rememberControlledSliderState(value = zoom, valueRange = 1f..2.5f),
            onValueChange = onZoomChange,
            modifier =
                Modifier.weight(1f).sliderValue(
                    name = stringResource(Res.string.rewind_zoom_label),
                    value = stringResource(Res.string.rewind_zoom_value, (zoom * 100).roundToInt()),
                ),
        )
    }
    Presence(value = caption.takeIf { it.isNotBlank() }) { shownCaption ->
        Text(shownCaption, style = MaterialTheme.typography.bodyLarge)
    }
}
