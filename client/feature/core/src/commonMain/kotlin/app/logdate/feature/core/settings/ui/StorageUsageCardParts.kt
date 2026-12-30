@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.touchShortcut
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import kotlin.math.sqrt

@Composable
internal fun KindShapes(
    shares: List<Float>,
    marks: List<KindMark>,
    palette: KindPalette,
    selected: Int?,
    onSelect: (Int) -> Unit,
    look: Offset,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth().clearAndSetSemantics { }) {
        val largest = shares.max().coerceAtLeast(MIN_REST)
        val wanted = shares.map { lerp(SMALLEST_SHAPE, LARGEST_SHAPE, sqrt(it / largest)) }
        val fit = (maxWidth * ROW_SHARE / wanted.rowWidth()).coerceAtMost(LARGEST_FIT)
        val sizes = wanted.map { it * fit }
        val height = SHAPES_HEIGHT * fit
        val rowStart = (maxWidth - sizes.rowWidth()) / 2
        Box(Modifier.fillMaxWidth().height(height))
        var x = rowStart
        sizes.forEachIndexed { index, size ->
            val isChosen = selected == index
            val grow by animateFloatAsState(
                when {
                    isChosen -> CHOSEN_GROWTH
                    selected != null -> RESTING_SHRINK
                    else -> 1f
                },
                MaterialTheme.motionScheme.defaultSpatialSpec(),
            )
            val lean by animateFloatAsState(if (isChosen) 0f else LEANS[index % LEANS.size], MaterialTheme.motionScheme.slowSpatialSpec())
            val tone by animateColorAsState(palette.toneFor(index, selected), MaterialTheme.motionScheme.fastEffectsSpec())
            val iconTone by animateColorAsState(palette.iconToneFor(index, selected), MaterialTheme.motionScheme.fastEffectsSpec())
            val depth = PARALLAX_STEP * (index + 1)
            val y = (height - size) * if (index % 2 == 0) HIGH else LOW
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .offset(x = x + depth * look.x, y = y + depth * look.y)
                        .size(size)
                        .zIndex(if (isChosen) 1f else 0f)
                        .graphicsLayer {
                            scaleX = grow
                            scaleY = grow
                            rotationZ = lean
                        }.clip(marks[index].shape)
                        .background(tone)
                        .touchShortcut(key = onSelect) { onSelect(index) }
                        .testTag(storageShapeTag(index)),
            ) {
                Icon(
                    imageVector = marks[index].icon,
                    contentDescription = null,
                    tint = iconTone,
                    modifier = Modifier.size(size * ICON_SHARE).graphicsLayer { rotationZ = -lean },
                )
            }
            if (index < sizes.lastIndex) x += size - min(size, sizes[index + 1]) * OVERLAP
        }
    }
}

private fun List<Dp>.rowWidth(): Dp {
    var width = 0.dp
    forEachIndexed { index, size ->
        width += size
        if (index < lastIndex) width -= min(size, this[index + 1]) * OVERLAP
    }
    return width
}

@Composable
internal fun UsageBar(
    shares: List<Float>,
    labels: List<String>,
    palette: KindPalette,
    descriptions: List<String>,
    selected: Int?,
    onSelect: ((Int) -> Unit)?,
    track: Color,
    modifier: Modifier = Modifier,
) {
    val widths = shares.map { if (it > 0f) it.coerceAtLeast(MIN_RUN) else 0f }
    val rest = (1f - widths.sum()).takeIf { it > MIN_REST } ?: 0f
    val lastRun = widths.indexOfLast { it > 0f }
    Row(
        modifier = modifier.fillMaxWidth().height(SettingsDefaults.MinimumTouchTarget),
        horizontalArrangement = PresenceArrangement.spacedBy(RUN_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        widths.forEachIndexed { index, width ->
            if (width <= 0f) return@forEachIndexed
            val isChosen = selected == index
            val height by animateDpAsState(if (isChosen) BAR_CHOSEN_HEIGHT else BAR_HEIGHT, MaterialTheme.motionScheme.fastSpatialSpec())
            val start by cornerAsState(
                if (isChosen) {
                    CHOSEN_CORNER
                } else if (index == 0) {
                    END_CORNER
                } else {
                    INNER_CORNER
                },
            )
            val end by cornerAsState(
                if (isChosen) {
                    CHOSEN_CORNER
                } else if (index == lastRun && rest == 0f) {
                    END_CORNER
                } else {
                    INNER_CORNER
                },
            )
            val tone by animateColorAsState(palette.toneFor(index, selected), MaterialTheme.motionScheme.fastEffectsSpec())
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(width)
                        .fillMaxHeight()
                        .then(
                            if (onSelect != null) {
                                Modifier
                                    .selectable(
                                        selected = isChosen,
                                        interactionSource = null,
                                        indication = null,
                                        onClick = { onSelect(index) },
                                    ).semantics { contentDescription = descriptions[index] }
                                    .testTag(storageSegmentTag(index))
                            } else {
                                Modifier.clearAndSetSemantics { }
                            },
                        ),
            ) {
                val fits = maxWidth >= LABEL_MIN_WIDTH
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(height)
                            .clip(RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end))
                            .background(tone),
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isChosen && fits && index < labels.size,
                        enter =
                            fadeIn(
                                MaterialTheme.motionScheme.fastEffectsSpec(),
                            ) + scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        Text(
                            text = labels.getOrElse(index) { "" },
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.onStrong,
                            maxLines = 1,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                    }
                }
            }
        }
        Presence(visible = rest > 0f, modifier = Modifier.weight(rest.coerceAtLeast(MIN_REST)), axis = PresenceAxis.None) {
            val start = if (lastRun >= 0) INNER_CORNER else END_CORNER
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(BAR_HEIGHT)
                    .clip(RoundedCornerShape(topStart = start, bottomStart = start, topEnd = END_CORNER, bottomEnd = END_CORNER))
                    .background(track),
            )
        }
    }
}

@Composable
private fun cornerAsState(target: Dp) = animateDpAsState(target, MaterialTheme.motionScheme.fastSpatialSpec())

@Composable
internal fun CategoryRow(
    name: String,
    size: String,
    percent: String,
    icon: ImageVector,
    tone: Color,
    iconTone: Color,
    isSelected: Boolean,
    isDimmed: Boolean,
    action: StorageKindAction?,
    actionTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strength by animateFloatAsState(if (isDimmed) DIMMED else 1f, MaterialTheme.motionScheme.fastEffectsSpec())
    val markTone by animateColorAsState(tone, MaterialTheme.motionScheme.fastEffectsSpec())
    val markIconTone by animateColorAsState(iconTone, MaterialTheme.motionScheme.fastEffectsSpec())
    val weight = if (isSelected) FontWeight.SemiBold else null
    Column(modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = strength }) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .heightIn(min = SettingsDefaults.MinimumTouchTarget)
                    .selectable(selected = isSelected, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(MARK_SIZE).background(markTone, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = markIconTone, modifier = Modifier.size(ButtonDefaults.IconSize))
            }
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = weight,
                modifier = Modifier.padding(start = Spacing.md),
            )
            Text(
                text = percent,
                style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current.copy(alpha = STORAGE_USAGE_QUIET_INK),
                modifier = Modifier.weight(1f).padding(start = Spacing.sm),
            )
            Text(size, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
        }
        AnimatedVisibility(
            visible = isSelected && action != null,
            enter =
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit =
                shrinkVertically(
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Button(
                onClick = { action?.onClick?.invoke() },
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        contentColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                modifier = Modifier.padding(start = MARK_SIZE + Spacing.md, bottom = Spacing.sm).testTag(actionTag),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(action?.label.orEmpty())
            }
        }
    }
}

private const val DIMMED = 0.55f
private const val MIN_RUN = 0.035f
private const val MIN_REST = 0.01f
private const val CHOSEN_GROWTH = 1.14f
private const val RESTING_SHRINK = 0.92f
private const val OVERLAP = 0.16f
private const val ROW_SHARE = 0.94f
private const val LARGEST_FIT = 1.5f
private const val ICON_SHARE = 0.4f
private const val HIGH = 0.15f
private const val LOW = 0.85f
private val LEANS = listOf(-8f, 10f, -14f, 6f, -4f)
private val SHAPES_HEIGHT = 136.dp
private val LARGEST_SHAPE = 128.dp
private val SMALLEST_SHAPE = 56.dp
private val PARALLAX_STEP = 3.dp
private val LABEL_MIN_WIDTH = 40.dp
private val BAR_HEIGHT = 32.dp
private val BAR_CHOSEN_HEIGHT = 44.dp
private val RUN_GAP = 3.dp
private val END_CORNER = Spacing.lg
private val INNER_CORNER = Spacing.xs
private val CHOSEN_CORNER = Spacing.md
private val MARK_SIZE = 32.dp
