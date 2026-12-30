@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.plan.cleanup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.core.settings.ui.formatByteSize
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.platform.LocalLogDateHaptics
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.delay
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.storage_cleanup_clear_selection
import logdate.client.feature.core.generated.resources.storage_cleanup_delete
import logdate.client.feature.core.generated.resources.storage_cleanup_deleted
import logdate.client.feature.core.generated.resources.storage_cleanup_failed
import logdate.client.feature.core.generated.resources.storage_cleanup_selected
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What sits at the bottom of the page. While things are chosen it is a bar that says how many and how
 * much room they take, and deletes them. Right after a deletion it is a snackbar that says how many are
 * gone, then leaves; it never shares the bar's round shape, which would make plain words look tappable.
 */
@Composable
internal fun CleanupBar(
    state: StorageCleanupUiState.Ready,
    onDelete: () -> Unit,
    actions: StorageCleanupActions,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalLogDateHaptics.current
    val outcome = state.outcome
    val content: BarContent? =
        when {
            state.selected.isNotEmpty() -> BarContent.Choosing(state.selected.size, state.selectedBytes, outcome?.failedCount ?: 0)
            outcome != null && outcome.deletedCount > 0 -> BarContent.Deleted(outcome.deletedCount)
            else -> null
        }
    // The bar keeps its last words while it slides away.
    var last by remember { mutableStateOf(content) }
    if (content != null) last = content
    val shown = last

    LaunchedEffect(content) {
        if (content is BarContent.Deleted) {
            haptics.saveSucceeded()
            delay(RESULT_SHOWN_MILLIS)
            actions.onResultShown()
        }
    }

    AnimatedVisibility(
        visible = content != null,
        enter =
            slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit =
            slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        ) {
            // Each keeps its own words while it fades, so the bar never empties as the result arrives.
            ContentSwap(
                targetState = shown,
                contentKey = { it is BarContent.Deleted },
                contentAlignment = Alignment.BottomCenter,
                label = "storage_cleanup_bar",
            ) { line ->
                when (line) {
                    is BarContent.Deleted -> {
                        DeletedMessage(line)
                    }

                    is BarContent.Choosing -> {
                        Surface(
                            shape = CircleShape,
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                            shadowElevation = BAR_ELEVATION,
                            modifier = Modifier.widthIn(max = BAR_MAX_WIDTH).fillMaxWidth().testTag(STORAGE_CLEANUP_BAR_TAG),
                        ) {
                            ChoosingLine(line, state.deleting, onDelete, actions.onClearSelection)
                        }
                    }

                    null -> {
                        Box(Modifier.heightIn(min = BAR_MIN_HEIGHT))
                    }
                }
            }
        }
    }
}

/** What the bottom of the page says. */
private sealed interface BarContent {
    data class Choosing(
        val count: Int,
        val bytes: Long,
        val failed: Int,
    ) : BarContent

    data class Deleted(
        val count: Int,
    ) : BarContent
}

@Composable
private fun ChoosingLine(
    content: BarContent.Choosing,
    deleting: Boolean,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        // The vertical padding lets the bar grow around larger text.
        modifier =
            Modifier
                .heightIn(
                    min = BAR_MIN_HEIGHT,
                ).padding(start = Spacing.xs, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClear,
            enabled = !deleting,
            modifier = Modifier.size(SettingsDefaults.MinimumTouchTarget).testTag(STORAGE_CLEANUP_CLEAR_TAG),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.storage_cleanup_clear_selection))
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = Spacing.xs)) {
            Text(
                text = pluralStringResource(Res.plurals.storage_cleanup_selected, content.count, content.count),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
            // Something that would not delete says so here, where the size was.
            val detail =
                when {
                    content.failed > 0 -> pluralStringResource(Res.plurals.storage_cleanup_failed, content.failed, content.failed)
                    content.bytes > 0 -> formatByteSize(content.bytes)
                    else -> null
                }
            Presence(value = detail) { shownDetail ->
                Text(
                    text = shownDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (content.failed > 0) colors.error else LocalContentColor.current.copy(alpha = CLEANUP_QUIET_INK),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (content.failed > 0) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                )
            }
        }
        Button(
            onClick = onDelete,
            enabled = !deleting,
            modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget).testTag(STORAGE_CLEANUP_DELETE_TAG),
            shapes = ButtonDefaults.shapes(),
        ) {
            ContentSwap(targetState = deleting, contentAlignment = Alignment.Center, label = "storage_cleanup_delete") { busy ->
                if (busy) {
                    LoadingIndicator(
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                        color = LocalContentColor.current,
                    )
                } else {
                    Text(stringResource(Res.string.storage_cleanup_delete))
                }
            }
        }
    }
}

@Composable
private fun DeletedMessage(content: BarContent.Deleted) {
    Snackbar(
        modifier =
            Modifier
                .widthIn(max = BAR_MAX_WIDTH)
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(STORAGE_CLEANUP_RESULT_TAG),
    ) {
        Text(pluralStringResource(Res.plurals.storage_cleanup_deleted, content.count, content.count))
    }
}

private val BAR_MAX_WIDTH = 480.dp
private val BAR_MIN_HEIGHT = 64.dp
private val BAR_ELEVATION = 3.dp
private const val RESULT_SHOWN_MILLIS = 4_000L
