@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.journals.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import app.logdate.ui.common.SettingsDefaults

internal fun LazyListScope.journalSettingsOverviewItems(
    uiState: JournalSettingsUiState.Loaded,
    onShareJournal: (() -> Unit)?,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    item {
        JournalOverviewSection(
            journal = uiState.journal,
            onShareJournal = onShareJournal,
            modifier = edgePadding,
        )
    }

    val insights = uiState.insights
    if (insights != null && insights.entryCount > 0) {
        item {
            JournalInsightsCard(
                insights = insights,
                modifier = edgePadding,
            )
        }
    }
}

internal fun LazyListScope.journalSettingsEditItems(
    uiState: JournalSettingsUiState.Loaded,
    canShareJournal: Boolean,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onRequestDelete: () -> Unit,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    item {
        JournalNameField(
            journalName = uiState.editedName,
            onNameChange = onNameChange,
            modifier = edgePadding,
        )
    }

    item {
        JournalDescriptionField(
            description = uiState.editedDescription,
            onDescriptionChange = onDescriptionChange,
            modifier = edgePadding,
        )
    }

    item {
        JournalPrivacySettings(
            canShareJournal = canShareJournal,
            modifier = edgePadding,
        )
    }

    item {
        JournalDangerZone(
            onDeleteClick = onRequestDelete,
            modifier = edgePadding,
        )
    }
}
