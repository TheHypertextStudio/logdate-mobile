@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import app.logdate.shared.model.MapPoint
import app.logdate.ui.audio.waveform.SoundWaveform
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaPaper
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaPaper
import app.logdate.ui.theme.onMediaScrim
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.cd_rewind_journal_photo
import logdate.client.feature.rewind.generated.resources.cd_rewind_video_frame
import logdate.client.feature.rewind.generated.resources.rewind_media_unavailable
import logdate.client.feature.rewind.generated.resources.rewind_recording_memory
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.sin

/** A real memory rendered on a depth plane inside a weekly Rewind overview card. */
internal sealed interface PortalArtifact {
    data class PhotoPrint(
        val uri: String,
        val words: String? = null,
        val isVideo: Boolean = false,
    ) : PortalArtifact

    data class NoteCard(
        val text: String,
    ) : PortalArtifact

    data class VoiceCard(
        val durationMs: Long,
        val transcript: String?,
        val seed: Int = 0,
    ) : PortalArtifact

    data class RouteCard(
        val points: List<MapPoint>,
        val primaryLocation: String?,
    ) : PortalArtifact
}

/** Renders one real memory object using LogDate's theme surfaces and typography. */
@Composable
internal fun RewindPortalArtifactView(
    artifact: PortalArtifact,
    foreground: Boolean,
    dateLabel: String,
    onImageAspect: (Float) -> Unit,
    modifier: Modifier = Modifier,
    wordsModifier: Modifier = Modifier,
) {
    ContentSwap(targetState = artifact, modifier = modifier, contentKey = { it::class }) { shown ->
        val fill = Modifier.fillMaxSize()
        when (shown) {
            is PortalArtifact.PhotoPrint -> PhotoPrintArtifact(shown, dateLabel, onImageAspect, fill)
            is PortalArtifact.NoteCard -> NoteCardArtifact(shown, foreground, wordsModifier, fill)
            is PortalArtifact.VoiceCard -> VoiceCardArtifact(shown, fill)
            is PortalArtifact.RouteCard -> RouteCardArtifact(shown, fill)
        }
    }
}

@Composable
private fun PhotoPrintArtifact(
    artifact: PortalArtifact.PhotoPrint,
    dateLabel: String,
    onImageAspect: (Float) -> Unit,
    modifier: Modifier,
) {
    var failed by remember(artifact.uri) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.mediaPaper)
            .padding(Spacing.sm),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = artifact.uri,
                contentDescription =
                    artifact.words ?: stringResource(
                        if (artifact.isVideo) Res.string.cd_rewind_video_frame else Res.string.cd_rewind_journal_photo,
                        dateLabel,
                    ),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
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
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onMediaPaper,
                    modifier = Modifier.padding(Spacing.lg),
                )
            }
            Presence(visible = artifact.isVideo, modifier = Modifier.align(Alignment.BottomEnd), axis = PresenceAxis.None) {
                Box(
                    Modifier
                        .padding(Spacing.sm)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(scheme.mediaScrim),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        PlatformIcons.play(),
                        contentDescription = null,
                        tint = scheme.onMediaScrim,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteCardArtifact(
    artifact: PortalArtifact.NoteCard,
    foreground: Boolean,
    wordsModifier: Modifier,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val container = if (isDark) scheme.surfaceContainerHigh else scheme.mediaPaper
    val content = if (isDark) scheme.onSurface else scheme.onMediaPaper
    val density = LocalDensity.current
    val style =
        if (foreground) {
            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal)
        } else {
            MaterialTheme.typography.bodyLarge
        }

    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(container)
            .padding(if (foreground) Spacing.xl else Spacing.lg),
        contentAlignment = if (foreground) Alignment.CenterStart else Alignment.BottomStart,
    ) {
        val lineHeight = with(density) { style.lineHeight.toDp().coerceAtLeast(18.dp) }
        val maxLines = (maxHeight / lineHeight).toInt().coerceIn(2, if (foreground) 6 else 4)
        Text(
            artifact.text,
            style = style.copy(textDirection = TextDirection.Content),
            color = content,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = wordsModifier,
        )
    }
}

@Composable
private fun VoiceCardArtifact(
    artifact: PortalArtifact.VoiceCard,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val roomForTranscript = LocalDensity.current.fontScale < 1.5f
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.tertiaryContainer)
            .padding(Spacing.lg),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm, Alignment.Top),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                PlatformIcons.mic(),
                contentDescription = stringResource(Res.string.rewind_recording_memory),
                tint = scheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            SoundWaveform(
                amplitudes = remember(artifact.seed) { sceneSound(artifact.seed) },
                progress = 1f,
                beadWidth = 3.dp,
                colors = SoundWaveformDefaults.colors(played = scheme.onTertiaryContainer),
                modifier = Modifier.weight(1f).height(28.dp),
            )
            Presence(value = artifact.durationMs.takeIf { it > 0 }, axis = PresenceAxis.Horizontal) { durationMs ->
                val seconds = durationMs / 1000
                Text(
                    "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = scheme.onTertiaryContainer,
                )
            }
        }
        Presence(value = artifact.transcript?.takeIf { it.isNotBlank() && roomForTranscript }) { transcript ->
            Text(
                transcript,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                color = scheme.onTertiaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RouteCardArtifact(
    artifact: PortalArtifact.RouteCard,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(Spacing.lg),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceContainer),
        ) {
            val routeColor = scheme.primary
            val markerRing = scheme.surfaceContainer
            Canvas(Modifier.fillMaxSize()) {
                val pts = artifact.points
                if (pts.size < 2) return@Canvas
                val minLat = pts.minOf { it.latitude }
                val maxLat = pts.maxOf { it.latitude }
                val minLon = pts.minOf { it.longitude }
                val maxLon = pts.maxOf { it.longitude }
                val latSpan = (maxLat - minLat).coerceAtLeast(0.001)
                val lonSpan = (maxLon - minLon).coerceAtLeast(0.001)
                val padX = size.width * 0.14f
                val padY = size.height * 0.18f
                val mapped =
                    pts.map { p ->
                        val nx = ((p.longitude - minLon) / lonSpan).toFloat()
                        val ny = (1.0 - (p.latitude - minLat) / latSpan).toFloat()
                        Offset(padX + nx * (size.width - padX * 2), padY + ny * (size.height - padY * 2))
                    }
                val path =
                    Path().apply {
                        moveTo(mapped.first().x, mapped.first().y)
                        mapped.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                drawPath(
                    path = path,
                    color = routeColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                listOf(mapped.first(), mapped.last()).forEach { end ->
                    drawCircle(markerRing, radius = 6.dp.toPx(), center = end)
                    drawCircle(routeColor, radius = 4.dp.toPx(), center = end)
                }
            }
        }
        Presence(value = artifact.primaryLocation?.takeIf { it.isNotBlank() }) { location ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PlatformIcons.location(), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                Text(
                    location,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A made-up voice for the tiny recorder in the scene, which stands for a recording rather than showing one. */
private fun sceneSound(seed: Int): List<SoundSample> {
    val levels = listOf(.12f, .24f, .4f, .16f, .5f, .28f, .14f, .34f, .2f, .28f)
    val shift = abs(seed) % levels.size
    return levels.indices.map { SoundSample(levels[(it + shift) % levels.size], lift = sin((it + shift) * .9f)) }
}
