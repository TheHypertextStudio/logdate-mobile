@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")

package app.logdate.ui.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.logdate.client.text.toUiText
import app.logdate.ui.theme.Spacing
import app.logdate.ui.timeline.newstuff.EndOfTimelineUiState
import app.logdate.ui.timeline.newstuff.TimelineList
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import app.logdate.ui.workspace.LocalWorkspaceChromeHidden
import app.logdate.ui.workspace.WorkspacePanel
import app.logdate.util.now
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.ui.generated.resources.*
import logdate.client.ui.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class TimelineUiState(
    val items: List<TimelineDayUiState> = emptyList(),
    val loadingState: TimelineLoadingState = TimelineLoadingState.Loaded,
    val isLoadingMore: Boolean = false,
    val hasMoreOlderContent: Boolean = false,
    val appendError: String? = null,
)

@Composable
fun TimelinePane(
    uiState: TimelineUiState,
    onNewEntry: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onVisibleAudioNoteIdsChanged: (Set<Uuid>) -> Unit = {},
    onLoadMoreOlder: () -> Unit = {},
    timelineSuggestion: TimelineSuggestionBlock? = null,
    listState: LazyListState = rememberLazyListState(),
    onStartWriting: () -> Unit = onNewEntry,
    onOpenDraft: (draftId: String) -> Unit = {},
    onShareMemory: (TimelineSuggestionBlockUiState) -> Unit = {},
    onImportBackup: () -> Unit = {},
    onDismissSuggestion: () -> Unit = {},
    onUseSuggestion: () -> Unit = {},
    onRecordVoice: () -> Unit = onStartWriting,
    birthday: Instant? = null,
    modifier: Modifier = Modifier,
    pendingMomentContent: @Composable (app.logdate.client.repository.moments.MarkedMoment) -> Unit = {},
    onOpenTextNote: (Uuid) -> Unit = {},
    onSignInToRestoreAccount: () -> Unit = {},
) {
    val endOfTimelineState by remember(birthday) {
        derivedStateOf {
            if (birthday != null && birthday != Instant.DISTANT_PAST) {
                val birthDate = birthday.toLocalDateTime(TimeZone.currentSystemDefault()).date
                val daysSinceBirth = (LocalDate.now().toEpochDays() - birthDate.toEpochDays()).toInt()
                EndOfTimelineUiState.BirthdayCelebration(birthDate, daysSinceBirth)
            } else {
                EndOfTimelineUiState.DiscoveryEasterEgg
            }
        }
    }

    val bottomInset = LocalWorkspaceBottomInset.current
    val chromeHidden = LocalWorkspaceChromeHidden.current

    WorkspacePanel(modifier) {
        Column {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                TimelineList(
                    uiState.items,
                    endOfTimelineState,
                    onOpenDay,
                    Modifier,
                    uiState.loadingState,
                    uiState.isLoadingMore,
                    uiState.hasMoreOlderContent,
                    uiState.appendError,
                    onLoadMoreOlder,
                    timelineSuggestion,
                    onStartWriting,
                    onOpenDraft,
                    onOpenDay,
                    onShareMemory,
                    onVisibleAudioNoteIdsChanged,
                    onImportBackup,
                    listState,
                    pendingMomentContent,
                    onOpenTextNote,
                    onDismissSuggestion = onDismissSuggestion,
                    onUseSuggestion = onUseSuggestion,
                    onRecordVoice = onRecordVoice,
                    onSignInToRestoreAccount = onSignInToRestoreAccount,
                )
                ScrollToTopButton(
                    listState = listState,
                    newestDayKey =
                        uiState.items
                            .firstOrNull()
                            ?.date
                            ?.toString(),
                    chromeHidden = chromeHidden,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = Spacing.lg, bottom = Spacing.lg + bottomInset),
                )
            }
        }
    }
}

@Composable
internal fun ScrollToTopButton(
    listState: LazyListState,
    newestDayKey: Any?,
    chromeHidden: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val panelCoroutineScope = rememberCoroutineScope()
    val currentNewestDayKey by rememberUpdatedState(newestDayKey)
    val currentChromeHidden by rememberUpdatedState(chromeHidden)
    val showScrollToTop by remember {
        derivedStateOf {
            isNewestDayScrolledAway(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                visibleItemKeys = listState.layoutInfo.visibleItemsInfo.map { it.key },
                newestDayKey = currentNewestDayKey,
                chromeHidden = currentChromeHidden,
            )
        }
    }

    fun scrollToTop() {
        panelCoroutineScope.launch {
            listState.animateScrollToItem(0)
        }
    }

    AnimatedVisibility(
        visible = showScrollToTop,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        ElevatedButton(
            onClick = ::scrollToTop,
            colors =
                ButtonDefaults.elevatedButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = null,
                modifier = Modifier.padding(end = Spacing.sm),
            )
            Text(stringResource(Res.string.back_to_today))
        }
    }
}

/**
 * Whether "Back to today" should show: phone chrome is visible, the list has moved, and the
 * newest day's content is no longer on screen. Its sticky header stays pinned while the day
 * scrolls, so only the content item tells whether the newest day can still be seen.
 */
internal fun isNewestDayScrolledAway(
    firstVisibleItemIndex: Int,
    visibleItemKeys: List<Any>,
    newestDayKey: Any?,
    chromeHidden: Boolean = false,
): Boolean = !chromeHidden && firstVisibleItemIndex > 0 && (newestDayKey == null || newestDayKey !in visibleItemKeys)

@Preview
@Composable
private fun TimelinePanePreview() {
    TimelinePane(
        uiState = TimelineUiState(),
        onOpenDay = {},
        onNewEntry = {},
        onVisibleAudioNoteIdsChanged = {},
        timelineSuggestion =
            TimelineSuggestionBlock.EmptyDay(
                locationName = "Dallas".toUiText(),
            ),
        birthday = Instant.fromEpochMilliseconds(1655342400000),
    )
}
