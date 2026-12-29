@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.rememberSystemReduceMotion
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.recorder_bubble_paused
import logdate.client.feature.editor.generated.resources.recorder_bubble_recording
import logdate.client.feature.editor.generated.resources.transcript_status_listening
import logdate.client.feature.editor.generated.resources.transcription_improving
import logdate.client.feature.editor.generated.resources.transcription_ready
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class StatusMarkShape(
    val lobes: Float,
    val amplitude: Float,
) {
    Clover4Leaf(lobes = 4f, amplitude = 0.21f),
    Cookie9Sided(lobes = 9f, amplitude = 0.10f),
    Sunny6Lobe(lobes = 6f, amplitude = 0.15f),
}

private object StatusMarkTokens {
    val MarkSize = 20.dp
    val LabelSpacing = 8.dp
    val OuterRadius = 8.2.dp
    val InnerRadius = 4.1.dp
    const val VOICE_SCALE_GAIN = 0.16f
    const val MORPH_CYCLE_DURATION_MS = 3_600
    const val CORE_PHASE_OFFSET = 0.65f
    const val POLYGON_STEPS = 56
}

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun RecordingTranscriptStatus(
    isPaused: Boolean,
    isFinal: Boolean,
    isRefining: Boolean,
    hasTranscript: Boolean,
    audioLevel: Float,
) {
    val label =
        when {
            isPaused -> stringResource(Res.string.recorder_bubble_paused)
            isRefining -> stringResource(Res.string.transcription_improving)
            isFinal -> stringResource(Res.string.transcription_ready)
            hasTranscript -> stringResource(Res.string.recorder_bubble_recording)
            else -> stringResource(Res.string.transcript_status_listening)
        }
    val labelColor = if (isRefining && !isPaused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ExpressiveTranscriptStatusMark(
            isPaused = isPaused,
            isFinal = isFinal,
            isRefining = isRefining,
            audioLevel = audioLevel,
        )
        Spacer(Modifier.width(StatusMarkTokens.LabelSpacing))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ExpressiveTranscriptStatusMark(
    isPaused: Boolean,
    isFinal: Boolean,
    isRefining: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val motion = MaterialTheme.motionScheme
    val isActive = !isPaused && !isFinal
    val activeFraction by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "Status shape active",
    )
    val voiceScale by animateFloatAsState(
        targetValue = if (isActive && !reduceMotion) 1f + StatusMarkTokens.VOICE_SCALE_GAIN * audioLevel.coerceIn(0f, 1f) else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "Status shape voice scale",
    )
    val containerColor by animateColorAsState(
        targetValue =
            when {
                isPaused -> MaterialTheme.colorScheme.surfaceContainerHighest
                isRefining -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
        animationSpec = motion.fastEffectsSpec(),
        label = "Status shape container",
    )
    val coreColor by animateColorAsState(
        targetValue =
            when {
                isPaused -> MaterialTheme.colorScheme.outline
                isRefining -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            },
        animationSpec = motion.fastEffectsSpec(),
        label = "Status shape core",
    )
    val transition = rememberInfiniteTransition(label = "transcript_status_morph")
    val morphCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = StatusMarkTokens.MORPH_CYCLE_DURATION_MS, easing = LinearEasing)),
        label = "Status morph cycle",
    )
    val shapeCount = StatusMarkShape.entries.size.toFloat()
    val morphPhase = if (reduceMotion) 0f else morphCycle * shapeCount
    val rotationRad = if (reduceMotion) 0f else morphCycle * 2f * PI.toFloat()

    Canvas(modifier = modifier.size(StatusMarkTokens.MarkSize)) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        drawExpressivePolarPolygon(
            centerX = centerX,
            centerY = centerY,
            baseRadius = StatusMarkTokens.OuterRadius.toPx() * voiceScale,
            morphPhase = morphPhase,
            lobeStrength = activeFraction,
            rotationRad = rotationRad,
            color = containerColor,
        )
        drawExpressivePolarPolygon(
            centerX = centerX,
            centerY = centerY,
            baseRadius = StatusMarkTokens.InnerRadius.toPx() * voiceScale,
            morphPhase = morphPhase + StatusMarkTokens.CORE_PHASE_OFFSET,
            lobeStrength = activeFraction,
            rotationRad = -rotationRad,
            color = coreColor,
        )
    }
}

private fun DrawScope.drawExpressivePolarPolygon(
    centerX: Float,
    centerY: Float,
    baseRadius: Float,
    morphPhase: Float,
    lobeStrength: Float,
    rotationRad: Float,
    color: Color,
) {
    val shapes = StatusMarkShape.entries
    val count = shapes.size
    val wrapped = ((morphPhase % count) + count) % count
    val indexA = wrapped.toInt() % count
    val indexB = (indexA + 1) % count
    val shapeA = shapes[indexA]
    val shapeB = shapes[indexB]
    val fraction = wrapped - wrapped.toInt()
    val smooth = fraction * fraction * (3f - 2f * fraction)
    val path = Path()
    for (step in 0..StatusMarkTokens.POLYGON_STEPS) {
        val theta = (step.toFloat() / StatusMarkTokens.POLYGON_STEPS) * (2f * PI.toFloat())
        val waveA = 1f + shapeA.amplitude * lobeStrength * cos(shapeA.lobes * theta)
        val waveB = 1f + shapeB.amplitude * lobeStrength * cos(shapeB.lobes * theta)
        val radius = baseRadius * (waveA * (1f - smooth) + waveB * smooth)
        val angle = theta + rotationRad
        val x = centerX + cos(angle) * radius
        val y = centerY + sin(angle) * radius
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}
