@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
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
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_body_no_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_body_with_host
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_pending_title
import logdate.client.feature.core.generated.resources.bluesky_migration_complete_title
import logdate.client.feature.core.generated.resources.bluesky_migration_done
import logdate.client.feature.core.generated.resources.bluesky_migration_media_items_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_articles_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_articles_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_galleries_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_identity_support
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_identity_title
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_left_behind_no_host
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_left_behind_support
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_left_behind_title
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_media_only_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_other_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_other_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_photos_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_posts_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_posts_support
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_profile_count
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_profile_label
import logdate.client.feature.core.generated.resources.bluesky_migration_moved_profile_support
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_activating
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_complete
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_staging
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_updating
import logdate.client.feature.core.generated.resources.bluesky_migration_progress_body
import logdate.client.feature.core.generated.resources.bluesky_migration_progress_title
import logdate.client.feature.core.generated.resources.bluesky_migration_recovery_keys_line
import logdate.client.feature.core.generated.resources.bluesky_migration_status_still_pending
import logdate.client.feature.core.generated.resources.bluesky_migration_what_moved_title
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ProgressStep(state: BlueskyMigrationUiState.Progress) {
    val activeOrder = state.currentStep.order
    val fraction = ((activeOrder + 1).coerceAtMost(4)).toFloat() / 4f
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_progress_title),
        supportingText = stringResource(Res.string.bluesky_migration_progress_body),
        onBack = null,
        progress = StepProgress(current = 4, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.VerifiedUser, mark = StepMark(MaterialShapes.Puffy)) },
        actions = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = "@${state.handle}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PhaseRow(
                    label = stringResource(Res.string.bluesky_migration_phase_staging),
                    phase = BlueskyMigrationProgressStep.STAGING,
                    activePhase = state.currentStep,
                )
                PhaseRow(
                    label = stringResource(Res.string.bluesky_migration_phase_updating),
                    phase = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
                    activePhase = state.currentStep,
                )
                PhaseRow(
                    label = stringResource(Res.string.bluesky_migration_phase_activating),
                    phase = BlueskyMigrationProgressStep.ACTIVATING,
                    activePhase = state.currentStep,
                )
                PhaseRow(
                    label = stringResource(Res.string.bluesky_migration_phase_complete),
                    phase = BlueskyMigrationProgressStep.COMPLETE,
                    activePhase = state.currentStep,
                )
            }
            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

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
            if (deactivated) {
                Res.string.bluesky_migration_complete_title
            } else {
                Res.string.bluesky_migration_complete_pending_title
            },
        )
    val supporting =
        when {
            deactivated && sourceHost.isNotBlank() -> {
                stringResource(Res.string.bluesky_migration_complete_body_with_host, handleLabel, sourceHost)
            }

            deactivated -> {
                stringResource(Res.string.bluesky_migration_complete_body_no_host, handleLabel)
            }

            sourceHost.isNotBlank() -> {
                stringResource(Res.string.bluesky_migration_complete_pending_body_with_host, sourceHost)
            }

            else -> {
                stringResource(Res.string.bluesky_migration_complete_pending_body_no_host)
            }
        }
    val heroIcon = if (deactivated) Icons.Outlined.CloudDone else Icons.Outlined.Schedule
    val heroMark =
        if (deactivated) {
            StepMark(MaterialShapes.Clover4Leaf)
        } else {
            StepMark(MaterialShapes.Pentagon, StepMarkTone.Secondary)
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
            StepPrimaryButton(text = stringResource(Res.string.bluesky_migration_done), onClick = actions.onClose)
            Presence(visible = !deactivated) {
                TextButton(
                    onClick = actions.onCheckStatus,
                    enabled = !state.isCheckingStatus,
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(Res.string.bluesky_migration_check_status))
                }
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        ) {
            Presence(value = completion.sourceDeactivationNote?.takeIf(String::isNotBlank).takeUnless { deactivated }) { note ->
                InfoLine(icon = Icons.Outlined.Schedule, text = note)
            }
            Presence(value = state.statusCheckNote?.takeIf { it.isNotBlank() && it != completion.sourceDeactivationNote }) {
                InfoLine(
                    icon = Icons.Outlined.Schedule,
                    text = stringResource(Res.string.bluesky_migration_status_still_pending),
                )
            }

            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.bluesky_migration_what_moved_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.headingText(),
                )

                Presence(visible = isIdentityOnly) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        OutcomeCategoryRow(
                            icon = Icons.Outlined.AlternateEmail,
                            headline = stringResource(Res.string.bluesky_migration_moved_identity_title),
                            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_identity_support, handleLabel)),
                        )
                        OutcomeCategoryRow(
                            icon = Icons.Outlined.CloudOff,
                            headline =
                                if (sourceHost.isNotBlank()) {
                                    stringResource(Res.string.bluesky_migration_moved_left_behind_title, sourceHost)
                                } else {
                                    stringResource(Res.string.bluesky_migration_moved_left_behind_no_host)
                                },
                            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_left_behind_support)),
                        )
                    }
                }

                Presence(visible = !isIdentityOnly) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        categories.forEach { category -> MovedCategoryRow(category) }
                    }
                }
            }

            Presence(visible = completion.rotationKeys.isNotEmpty()) {
                InfoLine(
                    icon = Icons.Outlined.Key,
                    text =
                        pluralStringResource(
                            Res.plurals.bluesky_migration_recovery_keys_line,
                            completion.rotationKeys.size,
                            completion.rotationKeys.size,
                        ),
                )
            }

            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun MovedCategoryRow(category: MovedCategorySummary) {
    val icon: ImageVector
    val headline: String
    val detailLines: List<String>
    when (category.kind) {
        MovedCategoryKind.POSTS -> {
            icon = Icons.Outlined.EditNote
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_posts_count, category.count, category.count)
            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_posts_support))
        }

        MovedCategoryKind.PHOTOS_AND_GALLERIES -> {
            icon = Icons.Outlined.PhotoLibrary
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_galleries_count, category.count, category.count)
            detailLines =
                buildList {
                    add(stringResource(Res.string.bluesky_migration_moved_photos_label))
                    if (category.mediaCount > 0) {
                        add(
                            pluralStringResource(
                                Res.plurals.bluesky_migration_media_items_count,
                                category.mediaCount,
                                category.mediaCount,
                            ),
                        )
                    }
                }
        }

        MovedCategoryKind.MEDIA_ONLY -> {
            icon = Icons.Outlined.PhotoLibrary
            headline = pluralStringResource(Res.plurals.bluesky_migration_media_items_count, category.count, category.count)
            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_media_only_label))
        }

        MovedCategoryKind.ARTICLES_AND_WRITING -> {
            icon = Icons.AutoMirrored.Outlined.Article
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_articles_count, category.count, category.count)
            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_articles_label))
        }

        MovedCategoryKind.PROFILE_AND_CONNECTIONS -> {
            icon = Icons.Outlined.Group
            headline = stringResource(Res.string.bluesky_migration_moved_profile_label)
            detailLines =
                listOf(
                    pluralStringResource(Res.plurals.bluesky_migration_moved_profile_count, category.count, category.count),
                    stringResource(Res.string.bluesky_migration_moved_profile_support),
                )
        }

        MovedCategoryKind.OTHER_ATMOSPHERE -> {
            icon = Icons.Outlined.Apps
            headline = pluralStringResource(Res.plurals.bluesky_migration_moved_other_count, category.count, category.count)
            detailLines = listOf(stringResource(Res.string.bluesky_migration_moved_other_label))
        }
    }
    OutcomeCategoryRow(icon = icon, headline = headline, detailLines = detailLines)
}

@Composable
private fun OutcomeCategoryRow(
    icon: ImageVector,
    headline: String,
    detailLines: List<String>,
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
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            detailLines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PhaseRow(
    label: String,
    phase: BlueskyMigrationProgressStep,
    activePhase: BlueskyMigrationProgressStep,
) {
    val phaseState =
        when {
            phase.order < activePhase.order -> PhaseVisualState.DONE
            phase.order == activePhase.order -> PhaseVisualState.ACTIVE
            else -> PhaseVisualState.PENDING
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        ContentSwap(targetState = phaseState, label = "phase_icon_${phase.name}") { visual ->
            when (visual) {
                PhaseVisualState.DONE -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                PhaseVisualState.ACTIVE -> {
                    LoadingIndicator(modifier = Modifier.size(20.dp).loadingDescription())
                }

                PhaseVisualState.PENDING -> {
                    Icon(
                        imageVector = Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (phaseState == PhaseVisualState.PENDING) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

private enum class PhaseVisualState { DONE, ACTIVE, PENDING }
