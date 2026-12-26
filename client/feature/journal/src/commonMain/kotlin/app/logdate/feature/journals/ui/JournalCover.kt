@file:Suppress("ktlint:standard:function-naming")

@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.journals.ui

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.Journal
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.ContextMenuArea
import app.logdate.ui.common.ContextMenuItem
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.focusRing
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.readableInkOn
import app.logdate.util.toReadableDateShort
import coil3.compose.AsyncImage
import logdate.client.feature.journal.generated.resources.Res
import logdate.client.feature.journal.generated.resources.last_updated_prefix
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal data class JournalCoverTransition(
    val visible: Boolean,
    val durationMillis: Int,
)

internal val LocalJournalCoverTransition = compositionLocalOf<JournalCoverTransition?> { null }

/** The widest a cover gets. */
internal val JournalCoverMaxWidth = 256.dp

/** How much text a cover has room for. */
private enum class CoverText {
    None,
    Title,
    TitleAndDate,
    ;

    companion object {
        fun of(coverWidth: Dp) =
            when {
                coverWidth < 64.dp -> None
                coverWidth < 128.dp -> Title
                else -> TitleAndDate
            }
    }
}

private val COMPACT_COVER_PADDING = 12.dp

/** From this text size on, a cover has room for its title alone. */
private const val LARGE_TEXT_SCALE = 1.5f

/**
 * Shape for individual journal cover items (rounded right edges, flat left like a book spine).
 */
internal val JournalShape =
    RoundedCornerShape(
        topEnd = 16.dp,
        bottomEnd = 16.dp,
    )

/**
 * A journal cover that displays basic information about a journal.
 *
 * The cover color is derived deterministically from the journal's ID,
 * giving each journal a unique visual identity. Text color adapts
 * based on background luminance.
 *
 * The cover keeps its shape at any size, and shows less of its text the smaller it is.
 *
 * @param opensJournal Whether tapping this cover opens its journal, so the cover grows into the page.
 */
@Composable
fun JournalCover(
    journal: Journal,
    modifier: Modifier = Modifier,
    onClick: JournalClickCallback? = null,
    contextMenuItems: List<ContextMenuItem> = emptyList(),
    enabled: Boolean = true,
    elevation: Dp = 0.dp,
    showLastUpdated: Boolean = true,
    opensJournal: Boolean = false,
) {
    BoxWithConstraints(modifier) {
        val text = CoverText.of(minOf(maxWidth, maxHeight * AspectRatios.JOURNAL_COVER))
        val roomForDate = text == CoverText.TitleAndDate && LocalDensity.current.fontScale < LARGE_TEXT_SCALE
        JournalCoverFace(
            journal,
            Modifier.widthIn(max = JournalCoverMaxWidth).aspectRatio(AspectRatios.JOURNAL_COVER),
            onClick,
            contextMenuItems,
            enabled,
            elevation,
            showLastUpdated = showLastUpdated && roomForDate,
            text = text,
            opensJournal = opensJournal,
        )
    }
}

@Composable
private fun JournalCoverFace(
    journal: Journal,
    modifier: Modifier,
    onClick: JournalClickCallback?,
    contextMenuItems: List<ContextMenuItem>,
    enabled: Boolean,
    elevation: Dp,
    showLastUpdated: Boolean,
    text: CoverText,
    opensJournal: Boolean,
) {
    val callerTransition = LocalJournalCoverTransition.current
    val sharedTransitionScope = LocalSharedTransitionScope.current

    val coverColor = remember(journal.id) { deriveCoverColor(journal.id) }

    val baseModifier =
        modifier
            .shadow(
                elevation = elevation,
                shape = JournalShape,
            ).background(
                color = coverColor,
                shape = JournalShape,
            ).let { mod ->
                if (onClick != null) {
                    mod.focusRing().clickableButton(enabled) { onClick(journal.id) }
                } else {
                    mod
                }
            }

    val hasCoverImage = journal.coverImageUri != null

    val textColor =
        remember(coverColor, hasCoverImage) { journalCoverInk(coverColor, hasCoverImage) }

    ContextMenuArea(items = contextMenuItems) {
        @StaticBranch(StaticBranchReason.OptionalSlot)
        if (sharedTransitionScope != null && callerTransition != null) {
            with(sharedTransitionScope) {
                Box(
                    modifier =
                        baseModifier.sharedElementWithCallerManagedVisibility(
                            rememberSharedContentState(TransitionKeys.journalContainerTransition(journal.id)),
                            visible = callerTransition.visible,
                            boundsTransform =
                                BoundsTransform { _, _ ->
                                    tween(callerTransition.durationMillis, easing = FastOutSlowInEasing)
                                },
                        ),
                ) {
                    JournalCoverContent(journal, textColor, showLastUpdated, text)
                }
            }
        } else {
            val pageBounds =
                if (opensJournal) Modifier.openedPageBounds(TransitionKeys.journalContainerTransition(journal.id)) else Modifier
            Box(modifier = pageBounds.then(baseModifier)) {
                JournalCoverContent(journal, textColor, showLastUpdated, text)
            }
        }
    }
}

@Composable
private fun BoxScope.JournalCoverContent(
    journal: Journal,
    textColor: Color,
    showLastUpdated: Boolean,
    text: CoverText,
) {
    // Cover image with scrim when available
    Presence(
        value = journal.coverImageUri,
        modifier = Modifier.matchParentSize(),
        axis = PresenceAxis.None,
    ) { uri ->
        AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(JournalShape),
        )
        val scrimColor = MaterialTheme.colorScheme.scrim
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops =
                                arrayOf(
                                    0.0f to Color.Transparent,
                                    0.4f to Color.Transparent,
                                    1.0f to scrimColor.copy(alpha = 0.7f),
                                ),
                        ),
                        shape = JournalShape,
                    ),
        )
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(if (text == CoverText.TitleAndDate) Spacing.lg else COMPACT_COVER_PADDING),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm, Alignment.Bottom),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            // A thumbnail stands beside its journal's name.
            text = if (text == CoverText.None) "" else journal.title,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            style = if (text == CoverText.TitleAndDate) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            color = textColor,
            overflow = TextOverflow.Ellipsis,
        )
        Presence(visible = showLastUpdated) {
            Text(
                stringResource(Res.string.last_updated_prefix, journal.lastUpdated.toReadableDateShort()),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
            )
        }
    }
}

@Preview
@Composable
fun JournalCoverPreview() {
    LogDateTheme {
        JournalCover(
            journal =
                Journal(
                    id = Uuid.random(),
                    title = "Diary",
                    description = "Description",
                    created = Clock.System.now(),
                    isFavorited = false,
                    lastUpdated = Clock.System.now(),
                ),
            modifier = Modifier.width(180.dp),
            elevation = 2.dp,
            onClick = {},
        )
    }
}

/** The color of words on a journal's cover. Over a photo they sit on a shade that is always dark. */
internal fun journalCoverInk(
    coverColor: Color,
    hasCoverImage: Boolean,
): Color = if (hasCoverImage) Color.White else readableInkOn(coverColor)
