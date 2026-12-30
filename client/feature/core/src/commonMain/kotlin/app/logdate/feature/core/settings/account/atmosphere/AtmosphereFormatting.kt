@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.formatting.asRelativeDate
import kotlinx.datetime.LocalDate
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.app_passwords_name_required
import logdate.client.feature.core.generated.resources.atmosphere_feedback_action_failed
import logdate.client.feature.core.generated.resources.atmosphere_feedback_all_apps_disconnected
import logdate.client.feature.core.generated.resources.atmosphere_feedback_app_disconnected
import logdate.client.feature.core.generated.resources.atmosphere_feedback_passkey_failed
import logdate.client.feature.core.generated.resources.atmosphere_feedback_password_revoked
import logdate.client.feature.core.generated.resources.atmosphere_feedback_publication_failed
import logdate.client.feature.core.generated.resources.atmosphere_feedback_publication_pending
import logdate.client.feature.core.generated.resources.atmosphere_scope_account_email
import logdate.client.feature.core.generated.resources.atmosphere_scope_atproto
import logdate.client.feature.core.generated.resources.atmosphere_scope_blob_upload
import logdate.client.feature.core.generated.resources.atmosphere_scope_fallback
import logdate.client.feature.core.generated.resources.atmosphere_scope_repo_write
import logdate.client.feature.core.generated.resources.atmosphere_scope_rpc
import logdate.client.feature.core.generated.resources.atmosphere_scope_transition_chat
import logdate.client.feature.core.generated.resources.atmosphere_scope_transition_generic
import logdate.client.feature.core.generated.resources.username_handle
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** Harmonious Material 3 Expressive tonal slots for Atmosphere app avatars. */
internal enum class AppTonalSlot {
    Primary,
    Secondary,
    Tertiary,
    Sage,
    Plum,
    Slate,
}

@Composable
internal fun appTonalColor(
    appName: String,
    slotOverride: AppTonalSlot? = null,
): Color {
    val colors = MaterialTheme.colorScheme
    val normalized = appName.trim().lowercase()
    val slot =
        slotOverride
            ?: when {
                normalized.startsWith("grain") -> AppTonalSlot.Sage
                normalized.startsWith("flashes") -> AppTonalSlot.Plum
                normalized.startsWith("leaflet") -> AppTonalSlot.Tertiary
                normalized.startsWith("smoke signal") -> AppTonalSlot.Secondary
                normalized.startsWith("bluesky") -> AppTonalSlot.Primary
                else -> AppTonalSlot.entries[abs(normalized.hashCode()) % AppTonalSlot.entries.size]
            }
    val isDark = colors.surface.luminance() < 0.5f
    return when (slot) {
        AppTonalSlot.Primary -> colors.primaryContainer
        AppTonalSlot.Secondary -> colors.secondaryContainer
        AppTonalSlot.Tertiary -> colors.tertiaryContainer
        AppTonalSlot.Sage -> if (isDark) Color(0xFF284130) else Color(0xFFD2E5D6)
        AppTonalSlot.Plum -> if (isDark) Color(0xFF47303E) else Color(0xFFEAD4E0)
        AppTonalSlot.Slate -> if (isDark) Color(0xFF2D3542) else Color(0xFFD8DEE9)
    }
}

/** Isolates `@handle` left-to-right so Unicode bidi never flips `@` to the end in RTL layouts. */
@Composable
internal fun formattedHandle(username: String): String = "\u2066${stringResource(Res.string.username_handle, username)}\u2069"

/** Formats raw OAuth scopes as a clean comma-separated phrase with no trailing punctuation. */
@Composable
internal fun formatAtmosphereScopes(rawScope: String): String {
    val tokens = rawScope.split(' ').map(String::trim).filter(String::isNotEmpty)
    if (tokens.isEmpty()) return stringResource(Res.string.atmosphere_scope_fallback)
    val labels =
        tokens.map { token ->
            when {
                token == "atproto" -> {
                    stringResource(Res.string.atmosphere_scope_atproto)
                }

                token == "transition:generic" -> {
                    stringResource(Res.string.atmosphere_scope_transition_generic)
                }

                token == "transition:chat.bsky" -> {
                    stringResource(Res.string.atmosphere_scope_transition_chat)
                }

                token.startsWith("account:email") || token == "transition:email" -> {
                    stringResource(Res.string.atmosphere_scope_account_email)
                }

                token.startsWith("repo:") -> {
                    stringResource(Res.string.atmosphere_scope_repo_write)
                }

                token.startsWith("blob:") -> {
                    stringResource(Res.string.atmosphere_scope_blob_upload)
                }

                token.startsWith("rpc:") -> {
                    stringResource(Res.string.atmosphere_scope_rpc)
                }

                else -> {
                    stringResource(Res.string.atmosphere_scope_fallback)
                }
            }
        }
    return labels.distinct().joinToString(", ")
}

/** Formats an ISO-8601 timestamp using the repository's localized relative date formatter. */
@Composable
internal fun formatReadableDate(iso: String): String {
    val datePart = iso.substringBefore('T').trim()
    val parsed = runCatching { LocalDate.parse(datePart) }.getOrNull() ?: return datePart.ifBlank { iso }
    return parsed.asRelativeDate(LocalToday.current)
}

internal suspend fun AtmosphereFeedback.message(): String =
    when (this) {
        AtmosphereFeedback.PublicationPending -> getString(Res.string.atmosphere_feedback_publication_pending)
        AtmosphereFeedback.PublicationFailed -> getString(Res.string.atmosphere_feedback_publication_failed)
        is AtmosphereFeedback.AppDisconnected -> getString(Res.string.atmosphere_feedback_app_disconnected, clientName)
        AtmosphereFeedback.AllAppsDisconnected -> getString(Res.string.atmosphere_feedback_all_apps_disconnected)
        is AtmosphereFeedback.AppPasswordRevoked -> getString(Res.string.atmosphere_feedback_password_revoked, name)
        AtmosphereFeedback.AppPasswordNameRequired -> getString(Res.string.app_passwords_name_required)
        AtmosphereFeedback.PasskeyFailed -> getString(Res.string.atmosphere_feedback_passkey_failed)
        AtmosphereFeedback.ActionFailed -> getString(Res.string.atmosphere_feedback_action_failed)
    }
