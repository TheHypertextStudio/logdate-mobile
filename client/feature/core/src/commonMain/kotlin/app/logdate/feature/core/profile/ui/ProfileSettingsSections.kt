@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.clickableButton
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.streak.Campfire
import app.logdate.ui.streak.CampfirePresentation
import app.logdate.ui.streak.campfireHeadline
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_information
import logdate.client.feature.core.generated.resources.authentication
import logdate.client.feature.core.generated.resources.birthday
import logdate.client.feature.core.generated.resources.birthday_not_set
import logdate.client.feature.core.generated.resources.campfire_profile_summary
import logdate.client.feature.core.generated.resources.edit_bio
import logdate.client.feature.core.generated.resources.journaling_stats
import logdate.client.feature.core.generated.resources.personal_information
import logdate.client.feature.core.generated.resources.profile
import logdate.client.feature.core.generated.resources.profile_authenticated
import logdate.client.feature.core.generated.resources.profile_bio_label
import logdate.client.feature.core.generated.resources.profile_bio_not_set
import logdate.client.feature.core.generated.resources.profile_member_since
import logdate.client.feature.core.generated.resources.profile_not_authenticated
import logdate.client.feature.core.generated.resources.username
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_save
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun ProfilePersonalInformationSection(
    profile: ProfileDisplayModel,
    onNavigateToBirthday: () -> Unit,
    onSaveBio: (String) -> Unit,
) {
    SettingsSection(
        title = stringResource(Res.string.personal_information),
        modifier = Modifier.padding(horizontal = Spacing.lg),
    ) {
        val formattedBirthday =
            if (profile.birthday == null || profile.birthday == Instant.DISTANT_PAST) {
                stringResource(Res.string.birthday_not_set)
            } else {
                formatDateLocalized(
                    profile.birthday
                        .toLocalDateTime(TimeZone.UTC)
                        .date,
                )
            }
        SettingsNavigationItem(
            title = stringResource(Res.string.birthday),
            description = formattedBirthday,
            icon = { Icon(Icons.Rounded.DateRange, contentDescription = null) },
            onClick = onNavigateToBirthday,
        )
        var editingBio by rememberSaveable { mutableStateOf(false) }
        var bioDraft by rememberSaveable(profile.editableBio) { mutableStateOf(profile.editableBio.orEmpty()) }
        ContentSwap(targetState = editingBio, label = "ProfileBio") { editing ->
            if (editing) {
                Column(modifier = Modifier.padding(Spacing.lg)) {
                    FilledTextField(
                        value = bioDraft,
                        onValueChange = { bioDraft = it },
                        label = { Text(stringResource(Res.string.profile_bio_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        singleLine = false,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        IconButton(onClick = { editingBio = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(UiRes.string.common_cancel))
                        }
                        IconButton(onClick = {
                            onSaveBio(bioDraft)
                            editingBio = false
                        }) {
                            Icon(Icons.Rounded.Check, contentDescription = stringResource(UiRes.string.common_save))
                        }
                    }
                }
            } else {
                SettingsRow(
                    headlineContent = { Text(stringResource(Res.string.profile_bio_label)) },
                    supportingContent = { Text(profile.editableBio ?: stringResource(Res.string.profile_bio_not_set)) },
                    trailingContent = {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(Res.string.edit_bio))
                    },
                    modifier = Modifier.clickableButton { editingBio = true },
                )
            }
        }
    }
}

@Composable
internal fun ProfileCampfireSection(campfire: CampfirePresentation) {
    SettingsSection(
        title = stringResource(Res.string.journaling_stats),
        modifier = Modifier.padding(horizontal = Spacing.lg),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Campfire(
                phase = campfire.phase,
                size = campfire.size,
                waitingForToday = campfire.isWaitingForToday,
                modifier = Modifier.size(SettingsDefaults.IconBadgeSize),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(campfireHeadline(campfire), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.campfire_profile_summary, campfire.runDays, campfire.totalDaysJournaled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ProfileAccountInformationSection(profile: ProfileDisplayModel) {
    SettingsSection(
        title = stringResource(Res.string.account_information),
        modifier = Modifier.padding(horizontal = Spacing.lg),
    ) {
        Presence(value = profile.username) { username ->
            ProfileInfoItem(
                icon = Icons.Rounded.Person,
                label = stringResource(Res.string.username),
                value = "@$username",
            )
        }

        Presence(value = profile.joinDate) { joinDate ->
            ProfileInfoItem(
                icon = Icons.Rounded.CalendarMonth,
                label = stringResource(Res.string.profile_member_since),
                value =
                    formatDateLocalized(
                        joinDate
                            .toLocalDateTime(TimeZone.currentSystemDefault())
                            .date,
                    ),
            )
        }

        SettingsFactRow(
            icon = Icons.Rounded.AccountCircle,
            title = stringResource(Res.string.authentication),
            text =
                if (profile.isAuthenticated) {
                    stringResource(Res.string.profile_authenticated)
                } else {
                    stringResource(Res.string.profile_not_authenticated)
                },
            modifier = Modifier.padding(SettingsDefaults.CardPadding),
        )
    }
}

@Composable
private fun ProfileInfoItem(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    SettingsFactRow(
        icon = icon,
        title = label,
        text = value,
        modifier = modifier.padding(SettingsDefaults.CardPadding),
    )
}
