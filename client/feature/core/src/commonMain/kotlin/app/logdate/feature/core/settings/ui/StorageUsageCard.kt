@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import app.logdate.shared.model.CloudObjectType
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.platform.LocalLogDateHaptics
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.storage_usage_category_description
import logdate.client.feature.core.generated.resources.storage_usage_hide_details
import logdate.client.feature.core.generated.resources.storage_usage_show_details
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

const val STORAGE_USAGE_DETAILS_TAG = "storage_usage_details"
const val STORAGE_USAGE_TOGGLE_TAG = "storage_usage_toggle"
const val STORAGE_USAGE_SHAPES_TAG = "storage_usage_shapes"

/** The test tag of the bar's run for the [index]th largest kind of stored thing. */
fun storageSegmentTag(index: Int): String = "storage_usage_segment_$index"

/** The test tag of the list row for the [index]th largest kind of stored thing. */
fun storageCategoryTag(index: Int): String = "storage_usage_category_$index"

/** The test tag of the shape drawn for the [index]th largest kind of stored thing. */
fun storageShapeTag(index: Int): String = "storage_usage_shape_$index"

/** The test tag of the button that opens the [index]th largest kind of stored thing. */
fun storageActionTag(index: Int): String = "storage_usage_action_$index"

/** Somewhere in the app to look through one kind of stored thing: the button's words and what it opens. */
data class StorageKindAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * How much of an account's storage is in use, and what fills it.
 */
@Composable
fun StorageUsageCard(
    title: String,
    status: String?,
    used: String,
    total: String?,
    usageDescription: String,
    fraction: Float,
    categories: List<StorageCategory>,
    modifier: Modifier = Modifier,
    actionFor: @Composable (StorageCategory) -> StorageKindAction? = { null },
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val colors = MaterialTheme.colorScheme
    val haptics = LocalLogDateHaptics.current
    val ink = colors.onSecondaryContainer
    val shown = categories.filter { it.usedBytes > 0 }.sortedByDescending { it.usedBytes }
    val tones = shown.indices.map { ink.copy(alpha = TONES[it.coerceAtMost(TONES.lastIndex)]) }
    val marks = shown.map { kindMark(it.type) }
    val usedBytes = shown.sumOf { it.usedBytes }.coerceAtLeast(1)
    val filled = fraction.coerceIn(0f, 1f)
    val shares = shown.map { filled * it.usedBytes / usedBytes }
    val percents = shares.map { percentText(it) }
    val actions = shown.map { actionFor(it) }
    val descriptions =
        shown.mapIndexed { index, category ->
            stringResource(
                Res.string.storage_usage_category_description,
                stringResource(category.name),
                category.formattedUsed,
                percents[index],
            )
        }
    val select: (Int) -> Unit = { index ->
        selected = if (selected == index) null else index
        expanded = true
        haptics.detentTick()
    }
    val palette =
        KindPalette(
            tones = tones,
            chosen = ink,
            resting = ink.copy(alpha = RESTING_INK),
            onStrong = colors.secondaryContainer,
            onQuiet = ink,
        )

    MaterialCard(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = colors.secondaryContainer,
        contentColor = ink,
        contentPadding = Spacing.xl,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.headingText())
                Presence(value = status) { shownStatus ->
                    Text(text = shownStatus, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = QUIET_INK))
                }
            }
            Presence(visible = shown.isNotEmpty(), axis = PresenceAxis.Horizontal) {
                val turn by animateFloatAsState(if (expanded) HALF_TURN else 0f, MaterialTheme.motionScheme.fastSpatialSpec())
                IconButton(
                    onClick = {
                        expanded = !expanded
                        if (!expanded) selected = null
                    },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = ink.copy(alpha = BUTTON_INK), contentColor = ink),
                    modifier = Modifier.size(SettingsDefaults.MinimumTouchTarget).testTag(STORAGE_USAGE_TOGGLE_TAG),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription =
                            stringResource(if (expanded) Res.string.storage_usage_hide_details else Res.string.storage_usage_show_details),
                        modifier = Modifier.rotate(turn),
                    )
                }
            }
        }
        Presence(value = Triple(shares, marks, palette).takeIf { shown.isNotEmpty() }) { (shownShares, shownMarks, shownPalette) ->
            val look by rememberDeviceParallax()
            KindShapes(
                shares = shownShares,
                marks = shownMarks,
                palette = shownPalette,
                selected = selected,
                onSelect = select,
                look = look,
                modifier = Modifier.padding(top = Spacing.lg).testTag(STORAGE_USAGE_SHAPES_TAG),
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.lg)
                    .clearAndSetSemantics { contentDescription = usageDescription },
        ) {
            Text(used, style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f).alignByBaseline())
            Presence(value = total, modifier = Modifier.alignByBaseline(), axis = PresenceAxis.Horizontal) { shownTotal ->
                Text(shownTotal, style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = QUIET_INK))
            }
        }
        Presence(visible = total != null) {
            UsageBar(
                shares = if (shown.isEmpty()) listOf(filled) else shares,
                labels = percents,
                palette = if (shown.isEmpty()) palette.copy(tones = listOf(ink)) else palette,
                descriptions = descriptions,
                selected = selected,
                onSelect = select.takeIf { shown.isNotEmpty() },
                track = ink.copy(alpha = TRACK_INK),
            )
        }
        AnimatedVisibility(
            visible = expanded && shown.isNotEmpty(),
            enter =
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit =
                shrinkVertically(
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Column(modifier = Modifier.padding(top = Spacing.sm).testTag(STORAGE_USAGE_DETAILS_TAG)) {
                shown.forEachIndexed { index, category ->
                    CategoryRow(
                        name = stringResource(category.name),
                        size = category.formattedUsed,
                        percent = percents[index],
                        icon = marks[index].icon,
                        tone = palette.toneFor(index, selected),
                        iconTone = palette.iconToneFor(index, selected),
                        isSelected = selected == index,
                        isDimmed = selected != null && selected != index,
                        action = actions[index],
                        actionTag = storageActionTag(index),
                        onClick = { select(index) },
                        modifier = Modifier.testTag(storageCategoryTag(index)),
                    )
                }
            }
        }
    }
}

internal data class KindPalette(
    val tones: List<Color>,
    val chosen: Color,
    val resting: Color,
    val onStrong: Color,
    val onQuiet: Color,
) {
    fun toneFor(
        index: Int,
        selected: Int?,
    ): Color =
        when (selected) {
            null -> tones[index.coerceAtMost(tones.lastIndex)]
            index -> chosen
            else -> resting
        }

    fun iconToneFor(
        index: Int,
        selected: Int?,
    ): Color =
        when {
            selected == index -> onStrong
            selected != null -> onQuiet
            index < FIRST_QUIET_TONE -> onStrong
            else -> onQuiet
        }
}

internal class KindMark(
    val icon: ImageVector,
    val shape: Shape,
)

@Composable
private fun kindMark(type: CloudObjectType?): KindMark =
    when (type) {
        CloudObjectType.IMAGE_NOTES -> KindMark(Icons.Rounded.Image, MaterialShapes.Cookie9Sided.toShape())
        CloudObjectType.VIDEO_NOTES -> KindMark(Icons.Rounded.Videocam, MaterialShapes.Sunny.toShape())
        CloudObjectType.VOICE_NOTES -> KindMark(Icons.Rounded.Mic, MaterialShapes.Clover4Leaf.toShape())
        CloudObjectType.TEXT_NOTES -> KindMark(Icons.AutoMirrored.Rounded.Notes, MaterialShapes.Cookie4Sided.toShape())
        CloudObjectType.JOURNAL_DATA -> KindMark(Icons.Rounded.Book, MaterialShapes.Flower.toShape())
        else -> KindMark(Icons.Rounded.Storage, CircleShape)
    }

private fun percentText(share: Float): String {
    val percent = (share * PERCENT).roundToInt()
    return if (percent < 1 && share > 0f) "<1%" else "$percent%"
}

private const val PERCENT = 100
internal const val STORAGE_USAGE_QUIET_INK = 0.78f
private const val QUIET_INK = STORAGE_USAGE_QUIET_INK
private const val RESTING_INK = 0.3f
private const val TRACK_INK = 0.1f
private const val BUTTON_INK = 0.08f
private const val HALF_TURN = 180f
private const val FIRST_QUIET_TONE = 2
private val TONES = listOf(1f, 0.7f, 0.48f, 0.32f)
