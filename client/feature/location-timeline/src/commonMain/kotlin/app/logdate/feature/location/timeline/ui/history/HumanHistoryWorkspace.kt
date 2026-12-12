@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.text.asString
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.PanelContainment
import app.logdate.ui.workspace.PanelGroup
import app.logdate.ui.workspace.WorkspaceSearchScope
import app.logdate.ui.workspace.WorkspaceSectionSwitch
import app.logdate.ui.workspace.WorkspaceSupportingSheet
import logdate.client.feature.location.timeline.generated.resources.Res
import logdate.client.feature.location.timeline.generated.resources.history_close
import logdate.client.feature.location.timeline.generated.resources.history_close_replay
import logdate.client.feature.location.timeline.generated.resources.history_places_count
import logdate.client.feature.location.timeline.generated.resources.history_replay
import logdate.client.feature.location.timeline.generated.resources.history_search
import logdate.client.feature.location.timeline.generated.resources.history_your_day
import logdate.client.feature.location.timeline.generated.resources.history_your_places
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HumanHistoryWorkspace(
    state: HumanLocationHistoryState,
    actions: HumanLocationHistoryActions,
    modifier: Modifier,
    mapContent: @Composable (Modifier) -> Unit,
    toolbarActions: @Composable RowScope.() -> Unit,
    supportingDetail: (@Composable () -> Unit)?,
    initialSupportingExtent: app.logdate.ui.workspace.SupportingExtent,
    mapAvailable: Boolean,
) {
    WorkspaceSearchScope(
        state.placesQuery,
        stringResource(Res.string.history_search),
        actions.onPlacesQuery,
        enabled = state.tab == HistoryTab.Places && supportingDetail == null && !state.detailVisible,
    )
    var replayVisible by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val placesState = rememberLazyListState()
    LaunchedEffect(state.selectedItemId, state.selectionRevision, state.tab, supportingDetail, state.detailVisible) {
        val selectedId = state.selectedItemId ?: return@LaunchedEffect
        if (state.tab == HistoryTab.Day && supportingDetail == null && !state.detailVisible) {
            // The list's first item is its header, so the visit at targetIndex sits one row lower.
            val targetIndex = state.items.indexOfFirst { it.id == selectedId }
            if (targetIndex >= 0) listState.animateScrollToItem(targetIndex + 1)
        }
    }
    PlatformBackHandler(enabled = state.detailVisible) { actions.onCloseDetail() }
    WorkspaceSupportingSheet(
        initialExtent = initialSupportingExtent,
        focusAvailable = mapAvailable,
        supportingContainment =
            if (state.tab == HistoryTab.Day ||
                supportingDetail != null ||
                state.detailVisible
            ) {
                PanelContainment.Working
            } else {
                PanelContainment.Collection
            },
        summary =
            state.recoveryMessage?.asString()
                ?: if (state.tab == HistoryTab.Day) {
                    state.dateLabel.asString()
                } else {
                    pluralStringResource(Res.plurals.history_places_count, state.places.size, state.places.size)
                },
        modifier = modifier.fillMaxSize(),
        header = {
            ContentSwap(targetState = state.detailVisible, label = "HistorySupportingHeader") { detail ->
                if (detail) {
                    FilledTonalButton(
                        onClick = actions.onCloseDetail,
                        shape = CircleShape,
                        colors =
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        contentPadding = PaddingValues(start = Spacing.md, end = 14.dp, top = 0.dp, bottom = 0.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(Res.string.history_close),
                            Modifier.padding(end = Spacing.xs).size(18.dp),
                        )
                        Text(
                            stringResource(Res.string.history_your_day),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                } else {
                    WorkspaceSectionSwitch(
                        HistoryTab.entries.map {
                            stringResource(
                                if (it ==
                                    HistoryTab.Day
                                ) {
                                    Res.string.history_your_day
                                } else {
                                    Res.string.history_your_places
                                },
                            )
                        },
                        state.tab.ordinal,
                        { actions.onTab(HistoryTab.entries[it]) },
                    )
                }
            }
        },
        headerActions = if (state.detailVisible || supportingDetail != null) ({}) else toolbarActions,
        summaryDetail = state.daySummary?.asString()?.takeIf { state.tab == HistoryTab.Day },
        supportingContextKey =
            if (supportingDetail !=
                null
            ) {
                "place"
            } else {
                state.selectedItemId.takeIf { state.detailVisible }
            },
        focus = { mapContent(Modifier.fillMaxSize()) },
        supporting = {
            val supportingMode =
                when {
                    supportingDetail != null -> {
                        HistorySupportingMode.Place(supportingDetail)
                    }

                    state.detailVisible && state.selectedItem != null -> {
                        HistorySupportingMode
                            .Detail(state.selectedItem!!)
                    }

                    state.tab == HistoryTab.Places -> {
                        HistorySupportingMode.Places
                    }

                    else -> {
                        HistorySupportingMode.Day
                    }
                }
            ContentSwap(targetState = supportingMode, contentKey = { it::class }, label = "HistorySupporting") { mode ->
                when (mode) {
                    is HistorySupportingMode.Place -> {
                        mode.content()
                    }

                    is HistorySupportingMode.Detail -> {
                        HistoryDetail(mode.item, actions)
                    }

                    HistorySupportingMode.Places -> {
                        HistoryPlacesList(
                            state,
                            actions,
                            placesState,
                            modifier = if (mapAvailable) Modifier else Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                            header = if (state.recoveryMessage != null) ({ HistoryRecovery(state, actions) }) else null,
                        )
                    }

                    HistorySupportingMode.Day -> {
                        HistoryDayList(state, actions, Modifier.fillMaxSize(), listState = listState) {
                            HistoryRecovery(state, actions)
                            HistoryDateHeader(state, actions)
                            TextButton(
                                onClick = {
                                    replayVisible = !replayVisible
                                    actions.onReplayPlaying?.invoke(false)
                                },
                                modifier = Modifier.padding(horizontal = Spacing.lg),
                            ) {
                                Text(
                                    stringResource(
                                        if (replayVisible) Res.string.history_close_replay else Res.string.history_replay,
                                    ),
                                )
                            }
                            Presence(visible = replayVisible) { HistoryReplay(state, actions) }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun HistoryRecovery(
    state: HumanLocationHistoryState,
    actions: HumanLocationHistoryActions,
) {
    Presence(value = state.recoveryMessage) { message ->
        PanelGroup(Modifier.fillMaxWidth().padding(Spacing.lg)) {
            Text(message.asString())
            val recoverAction =
                state.recoveryActionLabel?.let { label ->
                    actions.onRecover?.let { onRecover -> label to onRecover }
                }
            Presence(value = recoverAction) { (label, onRecover) ->
                TextButton(onClick = onRecover) { Text(label.asString()) }
            }
        }
    }
}

/** What the supporting panel shows. Detail and place content stay in place while their data updates. */
private sealed interface HistorySupportingMode {
    data class Place(
        val content: @Composable () -> Unit,
    ) : HistorySupportingMode

    data class Detail(
        val item: HistoryItemUi,
    ) : HistorySupportingMode

    data object Places : HistorySupportingMode

    data object Day : HistorySupportingMode
}
