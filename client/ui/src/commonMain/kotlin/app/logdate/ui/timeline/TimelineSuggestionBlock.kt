@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")

package app.logdate.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.logdate.client.text.UiText
import app.logdate.ui.common.MetadataChip
import app.logdate.ui.common.PeopleMetadataChip
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import kotlinx.datetime.LocalDate
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_dismiss
import logdate.client.ui.generated.resources.finish_draft
import logdate.client.ui.generated.resources.share_link
import logdate.client.ui.generated.resources.start_writing
import logdate.client.ui.generated.resources.suggestion_add_moment
import logdate.client.ui.generated.resources.suggestion_capture_for_event
import logdate.client.ui.generated.resources.suggestion_label_activity
import logdate.client.ui.generated.resources.suggestion_label_draft
import logdate.client.ui.generated.resources.suggestion_label_memory
import logdate.client.ui.generated.resources.suggestion_label_morning
import logdate.client.ui.generated.resources.suggestion_label_today
import logdate.client.ui.generated.resources.suggestion_label_trip
import logdate.client.ui.generated.resources.suggestion_label_upcoming
import logdate.client.ui.generated.resources.suggestion_media_item
import logdate.client.ui.generated.resources.suggestion_near_location
import logdate.client.ui.generated.resources.suggestion_record_voice
import logdate.client.ui.generated.resources.view_memory
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** Test tags for the suggestion block's actions. */
object TimelineSuggestionTags {
    const val ADD_MOMENT = "timeline_suggestion_add_moment"
    const val DISMISS = "timeline_suggestion_dismiss"
    const val RECORD_VOICE = "timeline_suggestion_record_voice"
}

/**
 * Represents different types of timeline suggestion blocks that can be shown to users.
 */
sealed interface TimelineSuggestionBlock {
    /**
     * The user has an unfinished draft to complete.
     */
    data class CompleteDraft(
        val draftId: String,
    ) : TimelineSuggestionBlock

    /**
     * Encourage writing when the user has no entries today.
     *
     * @property locationName Where the user is now, or null when it is not known.
     */
    data class EmptyDay(
        val locationName: UiText? = null,
    ) : TimelineSuggestionBlock

    /**
     * "On this day" memory recall — past entries worth revisiting.
     */
    data class MemoryRecall(
        val memoryDate: LocalDate,
        val title: String,
        val people: List<String> = emptyList(),
        val mediaUris: List<MediaObjectUiState> = emptyList(),
        val isAiGenerated: Boolean = false,
    ) : TimelineSuggestionBlock

    /**
     * An event the user has on their calendar that's about to start. Surfaces a "Capture for
     * this" action so the user can jump straight into recording before the event begins.
     */
    data class UpcomingEvent(
        val eventId: String,
        val title: String,
        val startTime: Instant,
        val placeName: String? = null,
    ) : TimelineSuggestionBlock

    /** A walk, ride or trip that lasted [minutes] just ended; [trip] for a vehicle. */
    data class AfterActivity(
        val minutes: Int,
        val trip: Boolean,
    ) : TimelineSuggestionBlock

    /** The person just woke up. */
    data object MorningStart : TimelineSuggestionBlock
}

data class TimelineSuggestionBlockUiState(
    val type: TimelineSuggestionBlockType,
    val message: String,
    val draftId: String? = null,
    val memoryDate: LocalDate? = null,
    val location: String? = null,
    val people: List<String> = emptyList(),
    val mediaUris: List<MediaObjectUiState> = emptyList(),
    val isAiGenerated: Boolean = false,
    val eventId: String? = null,
    val eventStartTime: Instant? = null,
    /** For [TimelineSuggestionBlockType.AFTER_ACTIVITY]: whether it was a trip in a vehicle. */
    val activityTrip: Boolean = false,
)

enum class TimelineSuggestionBlockType {
    /**
     * The user has an unfinished draft.
     */
    COMPLETE_DRAFT,

    /**
     * The user has no entries for today.
     */
    EMPTY_DAY,

    /**
     * A past memory worth revisiting — "on this day" style.
     */
    MEMORY_RECALL,

    /**
     * An upcoming event the user can capture media for.
     */
    UPCOMING_EVENT,

    /** A walk, ride or trip just ended, while activity awareness is on. */
    AFTER_ACTIVITY,

    /** The person just woke up, while activity awareness is on. */
    MORNING_START,
}

/**
 * A prompt to suggest adding memories to the timeline.
 *
 * One expressive card per suggestion: a shaped mark and label that say what kind of suggestion it
 * is, the message, any media or place it is about, and its actions along the card's bottom edge.
 * Every kind of suggestion has the same anatomy, so they read as one family on the timeline.
 */
@Composable
fun TimelineSuggestionBlock(
    state: TimelineSuggestionBlockUiState,
    onStartWriting: () -> Unit,
    onOpenDraft: (draftId: String) -> Unit,
    onViewMemoryDay: (LocalDate) -> Unit,
    onShareMemory: (TimelineSuggestionBlockUiState) -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
    onUse: () -> Unit = {},
    onRecordVoice: () -> Unit = onStartWriting,
) {
    val palette = SuggestionPalette.of(state.type)
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
        color = palette.container,
        contentColor = palette.content,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column {
            Row(
                modifier = Modifier.padding(Spacing.lg).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                SuggestionMark(type = state.type, activityTrip = state.activityTrip, palette = palette)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = suggestionLabel(state),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                    )
                    Text(state.message, style = MaterialTheme.typography.titleLarge)
                }
            }
            Presence(value = state.mediaUris.takeIf { it.isNotEmpty() }) { media ->
                RecentMediaCarousel(media)
            }
            SuggestionMetadata(state)
            SuggestionActions(
                state = state,
                palette = palette,
                onStartWriting = onStartWriting,
                onOpenDraft = onOpenDraft,
                onViewMemoryDay = onViewMemoryDay,
                onShareMemory = onShareMemory,
                onDismiss = onDismiss,
                onUse = onUse,
                onRecordVoice = onRecordVoice,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
            )
        }
    }
}

/** The card, text, accent and on-accent colors of one kind of suggestion. */
private data class SuggestionPalette(
    val container: Color,
    val content: Color,
    val accent: Color,
    val onAccent: Color,
) {
    companion object {
        @Composable
        fun of(type: TimelineSuggestionBlockType): SuggestionPalette {
            val scheme = MaterialTheme.colorScheme
            return when (type) {
                TimelineSuggestionBlockType.EMPTY_DAY -> {
                    SuggestionPalette(
                        scheme.tertiaryContainer,
                        scheme.onTertiaryContainer,
                        scheme.tertiary,
                        scheme.onTertiary,
                    )
                }

                else -> {
                    SuggestionPalette(
                        scheme.primaryContainer,
                        scheme.onPrimaryContainer,
                        scheme.primary,
                        scheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun suggestionLabel(state: TimelineSuggestionBlockUiState): String =
    when (state.type) {
        TimelineSuggestionBlockType.COMPLETE_DRAFT -> {
            stringResource(Res.string.suggestion_label_draft)
        }

        TimelineSuggestionBlockType.EMPTY_DAY -> {
            stringResource(Res.string.suggestion_label_today)
        }

        TimelineSuggestionBlockType.MEMORY_RECALL -> {
            stringResource(Res.string.suggestion_label_memory)
        }

        TimelineSuggestionBlockType.UPCOMING_EVENT -> {
            stringResource(Res.string.suggestion_label_upcoming)
        }

        TimelineSuggestionBlockType.AFTER_ACTIVITY -> {
            stringResource(
                if (state.activityTrip) Res.string.suggestion_label_trip else Res.string.suggestion_label_activity,
            )
        }

        TimelineSuggestionBlockType.MORNING_START -> {
            stringResource(Res.string.suggestion_label_morning)
        }
    }

private val SuggestionMarkSize = 44.dp
private val SuggestionMarkIconSize = 24.dp

/**
 * A filled expressive shape with an icon, different for each kind of suggestion, so a draft, a
 * memory and a morning prompt are told apart before their words are read. Decorative: the label
 * beside it says the same thing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionMark(
    type: TimelineSuggestionBlockType,
    activityTrip: Boolean,
    palette: SuggestionPalette,
) {
    val (polygon, icon) =
        when (type) {
            TimelineSuggestionBlockType.COMPLETE_DRAFT -> {
                MaterialShapes.Cookie9Sided to Icons.Rounded.EditNote
            }

            TimelineSuggestionBlockType.EMPTY_DAY -> {
                MaterialShapes.Sunny to Icons.Rounded.WbSunny
            }

            TimelineSuggestionBlockType.MEMORY_RECALL -> {
                MaterialShapes.Clover4Leaf to Icons.Rounded.History
            }

            TimelineSuggestionBlockType.UPCOMING_EVENT -> {
                MaterialShapes.Cookie4Sided to Icons.Rounded.Event
            }

            TimelineSuggestionBlockType.AFTER_ACTIVITY -> {
                MaterialShapes.SoftBurst to
                    if (activityTrip) Icons.Rounded.DirectionsCar else Icons.AutoMirrored.Rounded.DirectionsWalk
            }

            TimelineSuggestionBlockType.MORNING_START -> {
                MaterialShapes.VerySunny to Icons.Rounded.WbTwilight
            }
        }
    Box(
        modifier =
            Modifier
                .size(SuggestionMarkSize)
                .clip(polygon.toShape())
                .background(palette.accent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(SuggestionMarkIconSize))
    }
}

@Composable
private fun SuggestionMetadata(
    state: TimelineSuggestionBlockUiState,
    modifier: Modifier = Modifier,
) {
    val hasMetadata = state.people.isNotEmpty() || state.location != null

    // The row leaves with the people and place it last showed, so it never empties before it collapses.
    Presence(value = state.takeIf { hasMetadata }, modifier = modifier) { shown ->
        Row(
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            modifier =
                Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.sm,
                    bottom = Spacing.lg,
                ),
        ) {
            Presence(value = shown.people.takeIf { it.isNotEmpty() }, axis = PresenceAxis.Horizontal) { people ->
                PeopleMetadataChip(people)
            }
            Presence(value = shown.location, axis = PresenceAxis.Horizontal) { location ->
                MetadataChip(
                    label = stringResource(Res.string.suggestion_near_location, location),
                    icon = {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentMediaCarousel(
    mediaUris: List<MediaObjectUiState>,
    modifier: Modifier = Modifier,
) {
    val carouselState = rememberCarouselState(itemCount = mediaUris::size)

    HorizontalMultiBrowseCarousel(
        state = carouselState,
        preferredItemWidth = 200.dp,
        itemSpacing = Spacing.sm,
        contentPadding =
            PaddingValues(
                horizontal = Spacing.lg,
                vertical = Spacing.sm,
            ),
        modifier =
            modifier
                .height(142.dp)
                .fillMaxWidth(),
    ) {
        mediaUris.forEach { media ->
            key(media.uid) {
                AsyncImage(
                    model = media.uri,
                    contentDescription = stringResource(Res.string.suggestion_media_item),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.extraLarge),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

/**
 * The suggestion's actions, along the bottom edge of its card: the main one filled in the card's
 * accent, any other as text beside it. Both change shape under the finger.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionActions(
    state: TimelineSuggestionBlockUiState,
    palette: SuggestionPalette,
    onStartWriting: () -> Unit,
    onOpenDraft: (String) -> Unit,
    onViewMemoryDay: (LocalDate) -> Unit,
    onShareMemory: (TimelineSuggestionBlockUiState) -> Unit,
    onDismiss: () -> Unit,
    onUse: () -> Unit,
    onRecordVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
    val secondaryColors = ButtonDefaults.textButtonColors(contentColor = palette.content)

    @Composable
    fun Primary(
        label: String,
        icon: ImageVector?,
        tag: String?,
        onClick: () -> Unit,
    ) {
        Button(
            onClick = onClick,
            shapes = ButtonDefaults.shapes(),
            colors = primaryColors,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
        ) {
            @StaticBranch(StaticBranchReason.OptionalSlot)
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            }
            Text(label)
        }
    }

    @Composable
    fun Secondary(
        label: String,
        icon: ImageVector?,
        tag: String?,
        onClick: () -> Unit,
    ) {
        TextButton(
            onClick = onClick,
            shapes = ButtonDefaults.shapes(),
            colors = secondaryColors,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
        ) {
            @StaticBranch(StaticBranchReason.OptionalSlot)
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            }
            Text(label)
        }
    }

    @Composable
    fun Actions(content: @Composable RowScope.() -> Unit) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }

    ContentSwap(targetState = state, modifier = modifier, contentKey = { it.type }, label = "SuggestionActions") {
        shown,
        ->
        when (shown.type) {
            TimelineSuggestionBlockType.COMPLETE_DRAFT -> {
                Actions {
                    Primary(stringResource(Res.string.finish_draft), Icons.Rounded.EditNote, null) {
                        shown.draftId?.let(onOpenDraft)
                    }
                }
            }

            TimelineSuggestionBlockType.EMPTY_DAY -> {
                Actions {
                    Primary(stringResource(Res.string.start_writing), Icons.Rounded.EditNote, null, onStartWriting)
                }
            }

            TimelineSuggestionBlockType.MEMORY_RECALL -> {
                Actions {
                    Secondary(
                        stringResource(Res.string.share_link),
                        Icons.Rounded.Share,
                        "timeline_memory_share_action",
                    ) {
                        shown.memoryDate?.let { onShareMemory(shown) }
                    }
                    Primary(stringResource(Res.string.view_memory), Icons.Rounded.History, null) {
                        shown.memoryDate?.let(onViewMemoryDay)
                    }
                }
            }

            TimelineSuggestionBlockType.AFTER_ACTIVITY -> {
                Actions {
                    Secondary(
                        stringResource(Res.string.common_dismiss),
                        null,
                        TimelineSuggestionTags.DISMISS,
                        onDismiss,
                    )
                    Primary(stringResource(Res.string.suggestion_add_moment), null, TimelineSuggestionTags.ADD_MOMENT) {
                        onUse()
                        onStartWriting()
                    }
                }
            }

            TimelineSuggestionBlockType.MORNING_START -> {
                Actions {
                    Secondary(
                        stringResource(Res.string.common_dismiss),
                        null,
                        TimelineSuggestionTags.DISMISS,
                        onDismiss,
                    )
                    Primary(
                        stringResource(Res.string.suggestion_record_voice),
                        Icons.Rounded.Mic,
                        TimelineSuggestionTags.RECORD_VOICE,
                    ) {
                        onUse()
                        onRecordVoice()
                    }
                }
            }

            TimelineSuggestionBlockType.UPCOMING_EVENT -> {
                Actions {
                    Primary(
                        stringResource(Res.string.suggestion_capture_for_event),
                        Icons.Rounded.EditNote,
                        null,
                        onStartWriting,
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun TimelineSuggestionBlockPreview_MemoryRecall() {
    val state =
        TimelineSuggestionBlockUiState(
            type = TimelineSuggestionBlockType.MEMORY_RECALL,
            message = "Trip to Six Flags Over Texas",
            mediaUris =
                listOf(
                    MediaObjectUiState(uri = "https://picsum.photos/200/300", uid = "1"),
                    MediaObjectUiState(uri = "https://picsum.photos/200/300", uid = "2"),
                    MediaObjectUiState(uri = "https://picsum.photos/200/300", uid = "3"),
                    MediaObjectUiState(uri = "https://picsum.photos/200/300", uid = "4"),
                ),
            people = listOf("Lane", "Anna", "Willie", "Jake"),
        )
    TimelineSuggestionBlock(
        state,
        onStartWriting = {},
        onOpenDraft = {},
        onViewMemoryDay = {},
        onShareMemory = { _ -> },
    )
}

@Preview
@Composable
private fun TimelineSuggestionBlockPreview_CompleteDraft() {
    val state =
        TimelineSuggestionBlockUiState(
            type = TimelineSuggestionBlockType.COMPLETE_DRAFT,
            message = "Finish your draft while it's still fresh.",
            draftId = "draft-1",
        )
    TimelineSuggestionBlock(
        state,
        onStartWriting = {},
        onOpenDraft = {},
        onViewMemoryDay = {},
        onShareMemory = { _ -> },
    )
}

@Preview
@Composable
private fun TimelineSuggestionBlockPreview_EmptyDay() {
    val state =
        TimelineSuggestionBlockUiState(
            type = TimelineSuggestionBlockType.EMPTY_DAY,
            message = "What's going on?",
            location = "Dallas",
        )
    TimelineSuggestionBlock(
        state,
        onStartWriting = {},
        onOpenDraft = {},
        onViewMemoryDay = {},
        onShareMemory = { _ -> },
    )
}
