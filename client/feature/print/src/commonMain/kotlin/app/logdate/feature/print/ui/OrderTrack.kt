@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintRun
import app.logdate.feature.print.order.PrintStatus
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.theme.Spacing
import app.logdate.util.toReadableDateShort
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_dates
import logdate.client.feature.print.generated.resources.print_starts_at
import logdate.client.feature.print.generated.resources.print_step_ahead
import logdate.client.feature.print.generated.resources.print_step_done
import logdate.client.feature.print.generated.resources.print_step_now
import logdate.client.feature.print.generated.resources.print_track_arrived
import logdate.client.feature.print.generated.resources.print_track_arrives
import logdate.client.feature.print.generated.resources.print_track_mailed
import logdate.client.feature.print.generated.resources.print_track_paid
import logdate.client.feature.print.generated.resources.print_track_printed
import logdate.client.feature.print.generated.resources.print_track_printing
import logdate.client.feature.print.generated.resources.print_track_returned
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** How far along one step of an order is. */
internal enum class TrackState { Done, Now, Ahead, Wrong }

/** One step an order goes through, and when. */
internal data class TrackStep(
    val name: StringResource,
    val at: String,
    val state: TrackState,
)

/** The steps to show for this order, or none once it is cancelled or paid back. */
@Composable
internal fun PrintOrder.track(): List<TrackStep> {
    val arrives = stringResource(Res.string.print_dates, run.arrivesFrom.toReadableDateShort(), run.arrivesTo.toReadableDateShort())
    val mailed = run.mailsOn.toReadableDateShort()
    val paid = TrackStep(Res.string.print_track_paid, run.startedAt.toReadableDateShort(), TrackState.Done)
    return when (status) {
        PrintStatus.Open -> {
            listOf(
                paid.copy(at = run.startedAt.clockTime(), state = TrackState.Now),
                TrackStep(
                    Res.string.print_track_printing,
                    stringResource(Res.string.print_starts_at, run.printsAt.clockTime()),
                    TrackState.Ahead,
                ),
                TrackStep(Res.string.print_track_mailed, mailed, TrackState.Ahead),
                TrackStep(Res.string.print_track_arrives, arrives, TrackState.Ahead),
            )
        }

        PrintStatus.Printing -> {
            listOfNotNull(
                paid.takeUnless { run.isAgain },
                TrackStep(Res.string.print_track_printing, stringResource(Res.string.print_step_now), TrackState.Now),
                TrackStep(Res.string.print_track_mailed, mailed, TrackState.Ahead),
                TrackStep(Res.string.print_track_arrives, arrives, TrackState.Ahead),
            )
        }

        PrintStatus.Mailed, PrintStatus.Arrived -> {
            val hasArrived = status == PrintStatus.Arrived
            listOfNotNull(
                paid.takeUnless { run.isAgain },
                TrackStep(Res.string.print_track_printed, run.printsAt.toReadableDateShort(), TrackState.Done),
                TrackStep(Res.string.print_track_mailed, mailed, if (hasArrived) TrackState.Done else TrackState.Now),
                TrackStep(
                    if (hasArrived) Res.string.print_track_arrived else Res.string.print_track_arrives,
                    arrives,
                    if (hasArrived) TrackState.Now else TrackState.Ahead,
                ),
            )
        }

        PrintStatus.Returned -> {
            listOf(
                paid,
                TrackStep(Res.string.print_track_mailed, mailed, TrackState.Done),
                TrackStep(Res.string.print_track_returned, returnedAt?.toReadableDateShort().orEmpty(), TrackState.Wrong),
            )
        }

        PrintStatus.Cancelled, PrintStatus.Refunded -> {
            emptyList()
        }
    }
}

/**
 * The steps of an order from top to bottom. Done steps have a check, the current one a scalloped shape, and a
 * wavy line runs on to the step being worked toward.
 */
@Composable
internal fun OrderTrack(
    steps: List<TrackStep>,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        steps.forEachIndexed { index, step ->
            TrackRow(step, isLast = index == steps.lastIndex)
        }
    }
}

@Composable
private fun TrackRow(
    step: TrackStep,
    isLast: Boolean,
) {
    val progress =
        stringResource(
            when (step.state) {
                TrackState.Done -> Res.string.print_step_done
                TrackState.Now, TrackState.Wrong -> Res.string.print_step_now
                TrackState.Ahead -> Res.string.print_step_ahead
            },
        )
    val isCurrent = step.state == TrackState.Now || step.state == TrackState.Wrong
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) { stateDescription = progress },
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Column(Modifier.width(MarkSize).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            ContentSwap(step.state, Modifier.size(MarkSize), contentAlignment = Alignment.Center) { Mark(it) }
            ContentSwap(if (isLast) null else step.state, Modifier.weight(1f)) { Line(it) }
        }
        Row(
            Modifier
                .weight(
                    1f,
                ).heightIn(min = if (isLast) MarkSize else RowHeight)
                .padding(top = 2.dp, bottom = if (isLast) 0.dp else Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                stringResource(step.name),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else null,
            )
            Text(
                step.at,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun Mark(state: TrackState) {
    val colors = MaterialTheme.colorScheme
    val look =
        when (state) {
            TrackState.Done -> MarkLook(22, CircleShape, colors.primary)
            TrackState.Now -> MarkLook(28, MaterialShapes.Cookie9Sided.toShape(), colors.primary)
            TrackState.Wrong -> MarkLook(28, MaterialShapes.Cookie9Sided.toShape(), colors.error)
            TrackState.Ahead -> MarkLook(10, CircleShape, colors.outlineVariant)
        }
    Box(Modifier.size(MarkSize), contentAlignment = Alignment.Center) {
        Box(Modifier.size(look.size.dp).background(look.color, look.shape), contentAlignment = Alignment.Center) {
            Icon(
                if (state == TrackState.Wrong) Icons.Filled.PriorityHigh else Icons.Filled.Check,
                contentDescription = null,
                Modifier.size(16.dp),
                tint =
                    when (state) {
                        TrackState.Done, TrackState.Now -> colors.onPrimary
                        TrackState.Wrong -> colors.onError
                        TrackState.Ahead -> look.color
                    },
            )
        }
    }
}

private class MarkLook(
    val size: Int,
    val shape: Shape,
    val color: Color,
)

/** The line on to the next step: straight behind and ahead, a wave where the order is now. */
@Composable
private fun Line(after: TrackState?) {
    val color =
        when (after) {
            TrackState.Done, TrackState.Now -> MaterialTheme.colorScheme.primary
            TrackState.Wrong, TrackState.Ahead -> MaterialTheme.colorScheme.outlineVariant
            null -> Color.Transparent
        }
    Canvas(Modifier.width(MarkSize).fillMaxHeight().padding(vertical = 3.dp)) {
        val x = size.width / 2
        val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
        if (after == TrackState.Now) {
            val swing = 4.dp.toPx()
            val wave =
                Path().apply {
                    moveTo(x, 0f)
                    quadraticTo(x + swing, size.height / 4, x, size.height / 2)
                    quadraticTo(x - swing, size.height * 3 / 4, x, size.height)
                }
            drawPath(wave, color, style = stroke)
        } else {
            drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke.width, StrokeCap.Round)
        }
    }
}

private val MarkSize = 28.dp
private val RowHeight = 52.dp
