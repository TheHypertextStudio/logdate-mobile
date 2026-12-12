@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.privacy_auth_failed
import logdate.client.feature.core.generated.resources.privacy_auth_unavailable
import logdate.client.feature.core.generated.resources.privacy_authenticating
import logdate.client.feature.core.generated.resources.privacy_enrollment_required
import logdate.client.feature.core.generated.resources.privacy_preference_loading
import logdate.client.feature.core.generated.resources.privacy_preference_read_failed
import logdate.client.feature.core.generated.resources.privacy_preference_refreshing
import logdate.client.feature.core.generated.resources.privacy_preference_save_failed
import logdate.client.feature.core.generated.resources.privacy_preference_saving
import logdate.client.feature.core.generated.resources.privacy_security_update_required
import logdate.client.ui.generated.resources.common_retry
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun PrivacyPreferenceItem(
    title: String,
    description: String,
    state: PrivacyPreferenceState,
    onCheckedChange: (Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    ContentSwap(targetState = state, contentKey = { it::class }) { shownState ->
        when (shownState) {
            PrivacyPreferenceState.Loading -> {
                SettingsRow(
                    headlineContent = { Text(title) },
                    supportingContent = { Text(stringResource(Res.string.privacy_preference_loading)) },
                    trailingContent = { PrivacyPreferenceProgress() },
                )
            }

            PrivacyPreferenceState.Unavailable -> {
                SettingsRow(
                    headlineContent = { Text(title) },
                    supportingContent = { Text(stringResource(Res.string.privacy_preference_read_failed)) },
                    trailingContent = {
                        TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(UiRes.string.common_retry))
                        }
                    },
                )
            }

            is PrivacyPreferenceState.Available -> {
                ToggleSettingsItem(
                    title = title,
                    description = description,
                    checked = shownState.enabled,
                    onCheckedChange = onCheckedChange,
                    enabled = !shownState.isPending(),
                )
            }
        }
    }
    // The status is its own row beneath the toggle, shown while an operation runs, fails, or a refresh is under way.
    val withStatus =
        (state as? PrivacyPreferenceState.Available)?.takeIf {
            it.operation != PrivacyPreferenceOperation.Idle || it.isRefreshing || it.refreshFailed
        }
    Presence(value = withStatus) { available ->
        val pending = available.isPending()
        val failedOperation = available.operation as? PrivacyPreferenceOperation.Failed
        val status =
            when (val operation = available.operation) {
                PrivacyPreferenceOperation.Authenticating -> {
                    stringResource(Res.string.privacy_authenticating)
                }

                is PrivacyPreferenceOperation.Saving -> {
                    stringResource(Res.string.privacy_preference_saving)
                }

                is PrivacyPreferenceOperation.Failed -> {
                    stringResource(
                        when (operation.reason) {
                            PrivacyPreferenceFailure.SAVE -> Res.string.privacy_preference_save_failed
                            PrivacyPreferenceFailure.AUTHENTICATION -> Res.string.privacy_auth_failed
                            PrivacyPreferenceFailure.AUTHENTICATION_UNAVAILABLE -> Res.string.privacy_auth_unavailable
                            PrivacyPreferenceFailure.ENROLLMENT_REQUIRED -> Res.string.privacy_enrollment_required
                            PrivacyPreferenceFailure.SECURITY_UPDATE_REQUIRED -> Res.string.privacy_security_update_required
                        },
                    )
                }

                PrivacyPreferenceOperation.Idle -> {
                    // Only shown while refreshing or after a failed refresh.
                    if (available.isRefreshing) {
                        stringResource(Res.string.privacy_preference_refreshing)
                    } else {
                        stringResource(Res.string.privacy_preference_read_failed)
                    }
                }
            }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Presence(visible = pending || available.isRefreshing, axis = PresenceAxis.Horizontal) {
                PrivacyPreferenceProgress()
            }
            Text(
                text = status,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (failedOperation != null || available.refreshFailed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            Presence(
                visible = failedOperation != null || (available.refreshFailed && !pending),
                axis = PresenceAxis.Horizontal,
            ) {
                TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(UiRes.string.common_retry))
                }
            }
        }
    }
}

private fun PrivacyPreferenceState.Available.isPending(): Boolean =
    operation == PrivacyPreferenceOperation.Authenticating || operation is PrivacyPreferenceOperation.Saving

@Composable
private fun PrivacyPreferenceProgress() {
    val reduceMotion by rememberSystemReduceMotion()
    ContentSwap(targetState = reduceMotion) { shownReduceMotion ->
        if (shownReduceMotion) {
            Icon(Icons.Default.HourglassEmpty, contentDescription = null, modifier = Modifier.size(20.dp))
        } else {
            LoadingIndicator(modifier = Modifier.size(20.dp))
        }
    }
}
