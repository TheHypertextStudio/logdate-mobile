@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.cd_rewind_journal_photo
import logdate.client.feature.rewind.generated.resources.cd_rewind_video_frame
import logdate.client.feature.rewind.generated.resources.rewind_media_unavailable
import logdate.client.feature.rewind.generated.resources.rewind_recording_memory
import org.jetbrains.compose.resources.stringResource

/** A memory's own material, without a cover title, metadata row, or caption panel. */
@Composable
internal fun RewindSceneObject(
    memory: RewindSceneMemory,
    foreground: Boolean,
    dateLabel: String,
    writingStyle: TextStyle,
    onImageAspect: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    ContentSwap(targetState = memory, modifier = modifier, contentKey = { it::class }) { shown ->
        when (shown) {
            is RewindSceneMemory.Visual -> {
                var failed by remember(shown.uri) { mutableStateOf(false) }
                // Instant-print frame: paper borders the photo, with a deeper bottom chin.
                // The caller clips the whole object to 3.dp outer corners; the photo itself stays square.
                Column(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFFF9F1E5))
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 18.dp),
                ) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = shown.uri,
                            contentDescription =
                                shown.words ?: stringResource(
                                    if (shown.isVideo) Res.string.cd_rewind_video_frame else Res.string.cd_rewind_journal_photo,
                                    dateLabel,
                                ),
                            contentScale = if (foreground) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)),
                            onSuccess = {
                                failed = false
                                val image = it.result.image
                                if (image.height > 0) onImageAspect(image.width.toFloat() / image.height)
                            },
                            onError = { failed = true },
                        )
                        Presence(visible = failed, axis = PresenceAxis.None) {
                            Text(
                                stringResource(Res.string.rewind_media_unavailable),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                        Presence(visible = shown.isVideo, modifier = Modifier.align(Alignment.BottomEnd), axis = PresenceAxis.None) {
                            Icon(
                                PlatformIcons.play(),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.padding(16.dp).size(24.dp),
                            )
                        }
                    }
                }
            }

            is RewindSceneMemory.Writing -> {
                val density = LocalDensity.current
                val dark = MaterialTheme.colorScheme.surface.luminance() < 0.3f
                val paper = if (dark) Color(0xFF2B2522) else Color(0xFFF9F1E5)
                val ink = if (dark) Color(0xFFF3ECE4) else Color(0xFF1F1B18)
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .background(paper)
                        .padding(28.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val lineHeight = with(density) { writingStyle.lineHeight.toDp() }
                    val lines = (maxHeight / lineHeight).toInt().coerceIn(1, 10)
                    Text(
                        shown.text,
                        style = writingStyle,
                        color = ink,
                        maxLines = lines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            is RewindSceneMemory.Recording -> {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.tertiaryContainer).padding(20.dp),
                    verticalArrangement = PresenceArrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Row(horizontalArrangement = PresenceArrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            PlatformIcons.mic(),
                            stringResource(Res.string.rewind_recording_memory),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        RewindRecordingWaveform(MaterialTheme.colorScheme.onTertiaryContainer)
                        Presence(value = shown.durationMs.takeIf { it > 0 }, axis = PresenceAxis.Horizontal) { durationMs ->
                            val seconds = durationMs / 1000
                            Text(
                                "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                    val roomForTranscript = LocalDensity.current.fontScale < 1.5f
                    Presence(value = shown.transcript?.takeIf { it.isNotBlank() && roomForTranscript }) { transcript ->
                        Text(
                            transcript,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** A quiet row of vertical bars standing in for the recording's waveform. */
@Composable
private fun RewindRecordingWaveform(color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val heights = listOf(10.dp, 18.dp, 26.dp, 14.dp, 30.dp, 20.dp, 12.dp, 24.dp)
        heights.forEach { height ->
            Box(
                Modifier
                    .width(3.dp)
                    .height(height)
                    .clip(RoundedCornerShape(50))
                    .background(color),
            )
        }
    }
}
