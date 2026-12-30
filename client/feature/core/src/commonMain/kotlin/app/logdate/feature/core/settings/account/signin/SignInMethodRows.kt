@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.signin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.formatting.asRelativeDate
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.sign_in_methods_add_failed_already_here
import logdate.client.feature.core.generated.resources.sign_in_methods_add_failed_offline
import logdate.client.feature.core.generated.resources.sign_in_methods_add_failed_platform
import logdate.client.feature.core.generated.resources.sign_in_methods_add_failed_server
import logdate.client.feature.core.generated.resources.sign_in_methods_add_failed_signed_out
import logdate.client.feature.core.generated.resources.sign_in_methods_add_passkey
import logdate.client.feature.core.generated.resources.sign_in_methods_add_passkey_description
import logdate.client.feature.core.generated.resources.sign_in_methods_added_on
import logdate.client.feature.core.generated.resources.sign_in_methods_added_today
import logdate.client.feature.core.generated.resources.sign_in_methods_added_yesterday
import logdate.client.feature.core.generated.resources.sign_in_methods_adding_passkey
import logdate.client.feature.core.generated.resources.sign_in_methods_detail_pair
import logdate.client.feature.core.generated.resources.sign_in_methods_google
import logdate.client.feature.core.generated.resources.sign_in_methods_only_method
import logdate.client.feature.core.generated.resources.sign_in_methods_other_provider
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_failed_last
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_failed_offline
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_failed_server
import logdate.client.feature.core.generated.resources.sign_in_methods_remove_passkey_action
import logdate.client.feature.core.generated.resources.sign_in_methods_signed_in_on
import logdate.client.feature.core.generated.resources.sign_in_methods_signed_in_today
import logdate.client.feature.core.generated.resources.sign_in_methods_signed_in_yesterday
import logdate.client.feature.core.generated.resources.sign_in_methods_unnamed_passkey
import logdate.client.feature.core.generated.resources.sign_in_methods_used_on
import logdate.client.feature.core.generated.resources.sign_in_methods_used_today
import logdate.client.feature.core.generated.resources.sign_in_methods_used_yesterday
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PasskeyItem(
    passkey: PasskeyRow,
    isRemoving: Boolean,
    enabled: Boolean,
    failure: RemovePasskeyFailure?,
    onRemove: () -> Unit,
) {
    val name = passkey.deviceName ?: stringResource(Res.string.sign_in_methods_unnamed_passkey)
    SettingsRow(
        leadingContent = { Icon(Icons.Rounded.Key, contentDescription = null) },
        headlineContent = { Text(name) },
        supportingContent = {
            val dates = passkeyDates(passkey)
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Presence(value = failure) { Text(stringResource(it.message), color = MaterialTheme.colorScheme.error) }
                Text(
                    text =
                        if (passkey.canRemove) {
                            dates
                        } else {
                            stringResource(
                                Res.string.sign_in_methods_detail_pair,
                                dates,
                                stringResource(Res.string.sign_in_methods_only_method),
                            )
                        },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            val trailing =
                when {
                    isRemoving -> PasskeyTrailing.REMOVING
                    passkey.canRemove -> PasskeyTrailing.REMOVE
                    else -> null
                }
            Presence(value = trailing, axis = PresenceAxis.None) { shownTrailing ->
                ContentSwap(targetState = shownTrailing, contentAlignment = Alignment.Center, label = "passkey_trailing") { kind ->
                    when (kind) {
                        PasskeyTrailing.REMOVING -> {
                            LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize))
                        }

                        PasskeyTrailing.REMOVE -> {
                            IconButton(onClick = onRemove, enabled = enabled) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = stringResource(Res.string.sign_in_methods_remove_passkey_action, name),
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

private enum class PasskeyTrailing { REMOVING, REMOVE }

@Composable
private fun passkeyDates(passkey: PasskeyRow): String {
    val today = LocalToday.current
    val added =
        passkey.addedOn?.let {
            relativeDay(
                it,
                today,
                Res.string.sign_in_methods_added_today,
                Res.string.sign_in_methods_added_yesterday,
                Res.string.sign_in_methods_added_on,
            )
        }
    val used =
        passkey.lastUsedOn?.let {
            relativeDay(
                it,
                today,
                Res.string.sign_in_methods_used_today,
                Res.string.sign_in_methods_used_yesterday,
                Res.string.sign_in_methods_used_on,
            )
        }
    return when {
        added != null && used != null -> stringResource(Res.string.sign_in_methods_detail_pair, added, used)
        else -> added ?: used.orEmpty()
    }
}

@Composable
internal fun AddPasskeyItem(
    isAdding: Boolean,
    enabled: Boolean,
    failure: AddPasskeyFailure?,
    onClick: () -> Unit,
) {
    SimpleSettingsItem(
        title = stringResource(if (isAdding) Res.string.sign_in_methods_adding_passkey else Res.string.sign_in_methods_add_passkey),
        description = stringResource(failure?.message ?: Res.string.sign_in_methods_add_passkey_description),
        leadingContent = {
            ContentSwap(targetState = isAdding, contentAlignment = Alignment.Center, label = "add_passkey_mark") { adding ->
                if (adding) {
                    LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize))
                } else {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        },
        onClick = onClick,
        enabled = enabled,
        action = {},
    )
}

@Composable
internal fun LinkedProviderFact(provider: LinkedProviderRow) {
    val today = LocalToday.current
    val lastSignIn =
        provider.lastSignInOn?.let {
            relativeDay(
                it,
                today,
                Res.string.sign_in_methods_signed_in_today,
                Res.string.sign_in_methods_signed_in_yesterday,
                Res.string.sign_in_methods_signed_in_on,
            )
        }
    val detail =
        when {
            provider.email != null && lastSignIn != null -> {
                stringResource(
                    Res.string.sign_in_methods_detail_pair,
                    provider.email,
                    lastSignIn,
                )
            }

            else -> {
                provider.email ?: lastSignIn.orEmpty()
            }
        }
    val title =
        stringResource(
            when (provider.kind) {
                LinkedSignInProvider.Kind.GOOGLE -> Res.string.sign_in_methods_google
                LinkedSignInProvider.Kind.OTHER -> Res.string.sign_in_methods_other_provider
            },
        )
    SettingsFactRow(icon = Icons.Rounded.AccountCircle, title = title, text = detail)
}

@Composable
private fun relativeDay(
    date: LocalDate,
    today: LocalDate,
    todayText: StringResource,
    yesterdayText: StringResource,
    onDayText: StringResource,
): String =
    when (date) {
        today -> stringResource(todayText)
        today.minus(1, DateTimeUnit.DAY) -> stringResource(yesterdayText)
        else -> stringResource(onDayText, date.asRelativeDate(today))
    }

private val AddPasskeyFailure.message: StringResource
    get() =
        when (this) {
            AddPasskeyFailure.ALREADY_ON_THIS_DEVICE -> Res.string.sign_in_methods_add_failed_already_here
            AddPasskeyFailure.NOT_SIGNED_IN -> Res.string.sign_in_methods_add_failed_signed_out
            AddPasskeyFailure.OFFLINE -> Res.string.sign_in_methods_add_failed_offline
            AddPasskeyFailure.PLATFORM -> Res.string.sign_in_methods_add_failed_platform
            AddPasskeyFailure.SERVER -> Res.string.sign_in_methods_add_failed_server
        }

private val RemovePasskeyFailure.message: StringResource
    get() =
        when (this) {
            RemovePasskeyFailure.LAST_SIGN_IN_METHOD -> Res.string.sign_in_methods_remove_failed_last
            RemovePasskeyFailure.OFFLINE -> Res.string.sign_in_methods_remove_failed_offline
            RemovePasskeyFailure.SERVER -> Res.string.sign_in_methods_remove_failed_server
        }
