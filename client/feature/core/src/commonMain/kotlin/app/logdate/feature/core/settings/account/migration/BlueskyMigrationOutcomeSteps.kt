@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepProgress
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_migration_check_status
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_body_no_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_body_with_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_attention_no_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_attention_with_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_title
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_title
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_articles
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_bluesky_posts
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_compatible_feeds
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_connections
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_follows
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_galleries
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_likes
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_media_attachments
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_other
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_photos
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_profile
import logdate.client.feature.core.generated.resources.bluesky_migration_detail_reposts
import logdate.client.feature.core.generated.resources.bluesky_migration_done
import logdate.client.feature.core.generated.resources.bluesky_migration_finish_later
import logdate.client.feature.core.generated.resources.bluesky_migration_list_separator
import logdate.client.feature.core.generated.resources.bluesky_migration_media_items_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_articles_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_follows_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_galleries_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_identity_support
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_other_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_posts_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_profile_count
import logdate.client.feature.core.generated.resources.bluesky_migration_recovery_phrase_note
import logdate.client.feature.core.generated.resources.bluesky_migration_status_still_pending
import logdate.client.feature.core.generated.resources.bluesky_migration_stayed_content
import logdate.client.feature.core.generated.resources.bluesky_migration_stayed_label_no_host
import logdate.client.feature.core.generated.resources.bluesky_migration_stayed_label_with_host
import logdate.client.feature.core.generated.resources.bluesky_migration_what_moved_title
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CompleteStep(
    state: BlueskyMigrationUiState.Complete,
    actions: BlueskyMigrationActions,
) {
    val completion = state.completion
    val deactivated = completion.sourceDeactivated
    val sourceHost = state.sourceHost
    val handleLabel = "@${completion.handle}"
    val headline =
        stringResource(
            if (deactivated) Res.string.bluesky_migration_complete_title else Res.string.bluesky_migration_complete_pending_title,
        )
    val supporting =
        when {
            deactivated && sourceHost.isNotBlank() -> {
                stringResource(Res.string.bluesky_migration_complete_body_with_host, handleLabel, sourceHost)
            }

            deactivated -> {
                stringResource(Res.string.bluesky_migration_complete_body_no_host, handleLabel)
            }

            else -> {
                null
            }
        }
    val pendingMessage =
        if (sourceHost.isNotBlank()) {
            stringResource(Res.string.bluesky_migration_complete_pending_attention_with_host, sourceHost)
        } else {
            stringResource(Res.string.bluesky_migration_complete_pending_attention_no_host)
        }
    val heroIcon = if (deactivated) Icons.Outlined.CloudDone else Icons.Outlined.Schedule
    val heroMark =
        if (deactivated) {
            StepMark(MaterialShapes.Clover4Leaf, StepMarkTone.Primary)
        } else {
            StepMark(MaterialShapes.Pentagon, StepMarkTone.Tertiary)
        }
    val categories = state.movedCategories
    val isIdentityOnly = completion.mode == BlueskyMigrationMode.IDENTITY_ONLY && categories.isEmpty()

    StepScaffold(
        title = headline,
        supportingText = supporting,
        onBack = null,
        progress = StepProgress(current = 4, total = 4),
        hero = { StepHeroIcon(heroIcon, mark = heroMark) },
        actions = {
            ContentSwap(targetState = deactivated, label = "complete_primary_action") { isDone ->
                if (isDone) {
                    StepPrimaryButton(text = stringResource(Res.string.bluesky_migration_done), onClick = actions.onClose)
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        StepPrimaryButton(
                            text = stringResource(Res.string.bluesky_migration_check_status),
                            onClick = actions.onCheckStatus,
                            busy = state.isCheckingStatus,
                        )
                        TextButton(
                            onClick = actions.onClose,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(Res.string.bluesky_migration_finish_later))
                        }
                    }
                }
            }
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(visible = !deactivated) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(top = 2.dp).size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
                            Text(
                                text = pendingMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Presence(value = state.statusCheckNote?.takeIf(String::isNotBlank)) {
                                Text(
                                    text = stringResource(Res.string.bluesky_migration_status_still_pending),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
                ) {
                    Presence(visible = isIdentityOnly) {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            OutcomeCategoryRow(
                                icon = Icons.Outlined.AlternateEmail,
                                label = stringResource(Res.string.bluesky_migration_moved_label),
                                headline = handleLabel,
                                detail = stringResource(Res.string.bluesky_migration_moved_identity_support, handleLabel),
                            )
                            OutcomeCategoryRow(
                                icon = Icons.Outlined.CloudOff,
                                label =
                                    if (sourceHost.isNotBlank()) {
                                        stringResource(Res.string.bluesky_migration_stayed_label_with_host, sourceHost)
                                    } else {
                                        stringResource(Res.string.bluesky_migration_stayed_label_no_host)
                                    },
                                headline = stringResource(Res.string.bluesky_migration_stayed_content),
                                detail = null,
                            )
                        }
                    }

                    Presence(visible = !isIdentityOnly) {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            Text(
                                text = stringResource(Res.string.bluesky_migration_what_moved_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.headingText(),
                            )
                            categories.forEach { category -> MovedCategoryRow(category) }
                        }
                    }
                }
            }

            Presence(visible = completion.rotationKeys.isNotEmpty()) {
                InfoLine(
                    icon = Icons.Outlined.Shield,
                    text = stringResource(Res.string.bluesky_migration_recovery_phrase_note),
                )
            }

            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun MovedCategoryRow(category: MovedCategorySummary) {
    val separator = stringResource(Res.string.bluesky_migration_list_separator)
    val detailLabels = category.details.map { detailLabel(it) }
    val icon: ImageVector
    val headline: String
    val detail: String?
    when (category.kind) {
        MovedCategoryKind.POSTS -> {
            icon = Icons.Outlined.EditNote
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_posts_count, category.count, category.count)
            detail = detailLabels.joinToString(separator).takeIf(String::isNotBlank)
        }

        MovedCategoryKind.PHOTOS_AND_GALLERIES -> {
            icon = Icons.Outlined.PhotoLibrary
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_galleries_count, category.count, category.count)
            detail = detailLabels.joinToString(separator).takeIf(String::isNotBlank)
        }

        MovedCategoryKind.MEDIA_ONLY -> {
            icon = Icons.Outlined.PhotoLibrary
            headline = pluralStringResource(Res.plurals.bluesky_migration_media_items_count, category.count, category.count)
            detail = stringResource(Res.string.bluesky_migration_detail_media_attachments)
        }

        MovedCategoryKind.ARTICLES_AND_WRITING -> {
            icon = Icons.AutoMirrored.Outlined.Article
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_articles_count, category.count, category.count)
            detail = detailLabels.joinToString(separator).takeIf(String::isNotBlank)
        }

        MovedCategoryKind.PROFILE_AND_CONNECTIONS -> {
            icon = Icons.Outlined.Group
            headline =
                if (category.details == listOf(MovedCategoryDetail.FOLLOWS)) {
                    pluralStringResource(Res.plurals.bluesky_migration_moved_follows_count, category.count, category.count)
                } else {
                    pluralStringResource(Res.plurals.bluesky_migration_moved_profile_count, category.count, category.count)
                }
            detail = detailLabels.joinToString(separator).takeIf(String::isNotBlank)
        }

        MovedCategoryKind.OTHER_ATMOSPHERE -> {
            icon = Icons.Outlined.Apps
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_other_count, category.count, category.count)
            detail = stringResource(Res.string.bluesky_migration_detail_other)
        }
    }
    OutcomeCategoryRow(icon = icon, label = null, headline = headline, detail = detail)
}

@Composable
private fun detailLabel(detail: MovedCategoryDetail): String =
    stringResource(
        when (detail) {
            MovedCategoryDetail.BLUESKY_POSTS -> Res.string.bluesky_migration_detail_bluesky_posts
            MovedCategoryDetail.COMPATIBLE_FEEDS -> Res.string.bluesky_migration_detail_compatible_feeds
            MovedCategoryDetail.GALLERIES -> Res.string.bluesky_migration_detail_galleries
            MovedCategoryDetail.PHOTOS -> Res.string.bluesky_migration_detail_photos
            MovedCategoryDetail.ARTICLES -> Res.string.bluesky_migration_detail_articles
            MovedCategoryDetail.PROFILE_DETAILS -> Res.string.bluesky_migration_detail_profile
            MovedCategoryDetail.FOLLOWS -> Res.string.bluesky_migration_detail_follows
            MovedCategoryDetail.LIKES -> Res.string.bluesky_migration_detail_likes
            MovedCategoryDetail.REPOSTS -> Res.string.bluesky_migration_detail_reposts
            MovedCategoryDetail.CONNECTIONS -> Res.string.bluesky_migration_detail_connections
        },
    )

@Composable
private fun OutcomeCategoryRow(
    icon: ImageVector,
    label: String?,
    headline: String,
    detail: String?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp).size(22.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = PresenceArrangement.spacedBy(2.dp)) {
            Presence(value = label) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Presence(value = detail) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
