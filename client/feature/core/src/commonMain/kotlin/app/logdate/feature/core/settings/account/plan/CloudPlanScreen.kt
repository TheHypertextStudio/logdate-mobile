@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.plan

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.domain.account.CloudPlanProblem
import app.logdate.client.domain.storage.StoredKind
import app.logdate.feature.core.settings.ui.StorageUsageCard
import app.logdate.feature.core.settings.ui.formatByteSize
import app.logdate.feature.core.settings.ui.toStorageQuotaUi
import app.logdate.shared.model.EntitlementStatusWire
import app.logdate.shared.model.PlanOption
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsHeroCard
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.LocalLogDateHaptics
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.cloud_plan_awaiting_payment
import logdate.client.feature.core.generated.resources.cloud_plan_beta_body
import logdate.client.feature.core.generated.resources.cloud_plan_beta_title
import logdate.client.feature.core.generated.resources.cloud_plan_check_again
import logdate.client.feature.core.generated.resources.cloud_plan_dismiss
import logdate.client.feature.core.generated.resources.cloud_plan_fallback_name
import logdate.client.feature.core.generated.resources.cloud_plan_fix_payment
import logdate.client.feature.core.generated.resources.cloud_plan_none
import logdate.client.feature.core.generated.resources.cloud_plan_status_none
import logdate.client.feature.core.generated.resources.cloud_plan_status_past_due
import logdate.client.feature.core.generated.resources.cloud_plan_storage_description
import logdate.client.feature.core.generated.resources.cloud_plan_storage_description_unlimited
import logdate.client.feature.core.generated.resources.cloud_plan_storage_total
import logdate.client.feature.core.generated.resources.cloud_plan_title
import logdate.client.feature.core.generated.resources.cloud_plan_try_again
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

const val CLOUD_PLAN_ROOT_TAG = "cloud_plan_root"
const val CLOUD_PLAN_STORAGE_TAG = "cloud_plan_storage"
const val CLOUD_PLAN_PROBLEM_TAG = "cloud_plan_problem"
const val CLOUD_PLAN_BETA_TAG = "cloud_plan_beta"

/** The test tag of the card for the plan [planId]. */
fun cloudPlanCardTag(planId: String): String = "cloud_plan_card_$planId"

/** The test tag of the button on the card for the plan [planId]. */
fun cloudPlanActionTag(planId: String): String = "cloud_plan_action_$planId"

/** The LogDate Cloud plan an account is on, with buying, changing and cancelling where the server sells plans. */
@Composable
fun CloudPlanScreen(
    onBack: () -> Unit,
    onReview: ((StorageReview) -> Unit)? = null,
    onCleanUp: ((StoredKind) -> Unit)? = null,
    viewModel: CloudPlanViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(viewModel) {
        viewModel.pages.collect { address -> uriHandler.openUri(address) }
    }
    // Paying happens in the browser. Coming back to the app is when its result is worth reading.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkPayment() }

    CloudPlanContent(
        state = state,
        onBack = onBack,
        onReview = onReview,
        onCleanUp = onCleanUp,
        actions =
            CloudPlanActions(
                onRetry = viewModel::load,
                onSelectInterval = viewModel::selectInterval,
                onBuy = viewModel::buy,
                onChange = viewModel::change,
                onCancel = viewModel::cancel,
                onKeep = viewModel::keep,
                onPaymentDetails = viewModel::openPaymentDetails,
                onCheckPayment = viewModel::checkPayment,
                onDismissProblem = viewModel::dismissProblem,
            ),
    )
}

/** What the Plan screen can ask for. */
data class CloudPlanActions(
    val onRetry: () -> Unit = {},
    val onSelectInterval: (app.logdate.shared.model.BillingInterval) -> Unit = {},
    val onBuy: (planId: String) -> Unit = {},
    val onChange: (planId: String) -> Unit = {},
    val onCancel: () -> Unit = {},
    val onKeep: () -> Unit = {},
    val onPaymentDetails: () -> Unit = {},
    val onCheckPayment: () -> Unit = {},
    val onDismissProblem: () -> Unit = {},
)

/** A change that charges or ends something, waiting for the person to confirm it. */
internal sealed interface PendingChange {
    data class MoveTo(
        val plan: PlanOption,
    ) : PendingChange

    data class Bill(
        val plan: PlanOption,
        val interval: app.logdate.shared.model.BillingInterval,
    ) : PendingChange

    data object Cancel : PendingChange
}

@Composable
fun CloudPlanContent(
    state: CloudPlanUiState,
    onBack: () -> Unit,
    actions: CloudPlanActions = CloudPlanActions(),
    onReview: ((StorageReview) -> Unit)? = null,
    onCleanUp: ((StoredKind) -> Unit)? = null,
) {
    var pending by remember { mutableStateOf<PendingChange?>(null) }

    SettingsScaffold(
        title = stringResource(Res.string.cloud_plan_title),
        onBack = onBack,
        modifier = Modifier.testTag(CLOUD_PLAN_ROOT_TAG),
    ) {
        when (state) {
            CloudPlanUiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(Spacing.xl), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.loadingDescription())
                    }
                }
            }

            is CloudPlanUiState.Unavailable -> {
                item { UnavailablePlan(state.problem, actions.onRetry) }
            }

            is CloudPlanUiState.Ready -> {
                val subscription = state.subscription
                item { StorageInUse(state, onReview, onCleanUp) }
                if (subscription.includedWithBeta) item { BetaMoment() }
                if (subscription.status == EntitlementStatusWire.PAST_DUE) {
                    item {
                        Notice(
                            message = stringResource(Res.string.cloud_plan_status_past_due),
                            action = stringResource(Res.string.cloud_plan_fix_payment),
                            onAction = actions.onPaymentDetails,
                            enabled = !state.working && subscription.paymentDetailsAvailable,
                            isError = true,
                        )
                    }
                }
                if (state.awaitingPayment) {
                    item {
                        Notice(
                            message = stringResource(Res.string.cloud_plan_awaiting_payment),
                            action = stringResource(Res.string.cloud_plan_check_again),
                            onAction = actions.onCheckPayment,
                            enabled = !state.working,
                        )
                    }
                }
                state.problem?.let { problem ->
                    item {
                        Notice(
                            message = problemText(problem),
                            action = stringResource(Res.string.cloud_plan_dismiss),
                            onAction = actions.onDismissProblem,
                            isError = true,
                            messageTag = CLOUD_PLAN_PROBLEM_TAG,
                        )
                    }
                }
                val offers = state.offers
                if (offers.isNotEmpty()) {
                    item {
                        Offers(
                            state = state,
                            offers = offers,
                            onSelectInterval = actions.onSelectInterval,
                            onAction = { plan, action ->
                                when (action) {
                                    PlanAction.Buy -> actions.onBuy(plan.id)
                                    PlanAction.Switch -> pending = PendingChange.MoveTo(plan)
                                    is PlanAction.BillAt, PlanAction.None -> Unit
                                }
                            },
                        )
                    }
                }
                if (state.isPaying) {
                    item {
                        Billing(
                            state = state,
                            actions = actions,
                            onBillAt = { plan, interval -> pending = PendingChange.Bill(plan, interval) },
                            onCancel = { pending = PendingChange.Cancel },
                        )
                    }
                }
            }
        }
    }

    val ready = state as? CloudPlanUiState.Ready
    val change = pending
    val confirmation = if (ready != null && change != null) ready to change else null
    confirmation?.let { (shownReady, shownChange) ->
        ConfirmChange(
            change = shownChange,
            state = shownReady,
            onConfirm = {
                pending = null
                when (shownChange) {
                    is PendingChange.MoveTo -> {
                        actions.onChange(shownChange.plan.id)
                    }

                    is PendingChange.Bill -> {
                        actions.onSelectInterval(shownChange.interval)
                        actions.onChange(shownChange.plan.id)
                    }

                    PendingChange.Cancel -> {
                        actions.onCancel()
                    }
                }
            },
            onDismiss = { pending = null },
        )
    }
}

/**
 * The plans to move to. The plan the account is on is the storage card, and the plan a beta member
 * keeps at no charge is reached by cancelling, so neither is offered here.
 */
private val CloudPlanUiState.Ready.offers: List<PlanOption>
    get() = plans.filter { it.id != subscription.planId && it.id != subscription.freePlanId }

@Composable
private fun UnavailablePlan(
    problem: CloudPlanProblem,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding, vertical = Spacing.xl),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = problemText(problem),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(CLOUD_PLAN_PROBLEM_TAG),
        )
        // Signing in and switching provider happen elsewhere; trying again only helps the rest.
        Presence(visible = problem != CloudPlanProblem.SignedOut && problem != CloudPlanProblem.NoBilling) {
            FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(Res.string.cloud_plan_try_again)) }
        }
    }
}

@Composable
private fun StorageInUse(
    state: CloudPlanUiState.Ready,
    onReview: ((StorageReview) -> Unit)?,
    onCleanUp: ((StoredKind) -> Unit)?,
) {
    ContentSwap(
        targetState = state,
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        contentKey = { it.subscription.planId == null },
        label = "cloud_plan_storage",
    ) { shown ->
        val subscription = shown.subscription
        if (subscription.planId == null) {
            SettingsHeroCard(
                title = stringResource(Res.string.cloud_plan_none),
                description = stringResource(Res.string.cloud_plan_status_none),
            )
        } else {
            val plan = shown.plans.firstOrNull { it.id == subscription.planId }
            val included = subscription.storageIncludedBytes
            val total = included?.let { it + (plan?.extraStorage?.stepBytes ?: 0L) * subscription.extraStorageSteps }
            val used = formatByteSize(subscription.storageUsedBytes)
            val price = subscription.interval?.let { interval -> plan?.priceFor(interval)?.let { priceText(it.formatted(), interval) } }
            StorageUsageCard(
                title = plan?.name ?: stringResource(Res.string.cloud_plan_fallback_name),
                status = price,
                used = used,
                total =
                    total?.let {
                        val percent = if (it > 0) (subscription.storageUsedBytes * PERCENT / it).coerceIn(0, PERCENT) else 0
                        stringResource(Res.string.cloud_plan_storage_total, "$percent%", formatByteSize(it))
                    },
                usageDescription =
                    if (total != null) {
                        stringResource(Res.string.cloud_plan_storage_description, used, formatByteSize(total))
                    } else {
                        stringResource(Res.string.cloud_plan_storage_description_unlimited, used)
                    },
                fraction = if (total != null && total > 0) subscription.storageUsedBytes.toFloat() / total else 0f,
                categories =
                    shown.storageBreakdown
                        ?.toStorageQuotaUi()
                        ?.categories
                        .orEmpty(),
                modifier = Modifier.testTag(CLOUD_PLAN_STORAGE_TAG),
                actionFor = { category -> reviewAction(category, onReview, onCleanUp) },
            )
        }
    }
}

@Composable
private fun BetaMoment() {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalLogDateHaptics.current
    val reduceMotion by rememberSystemReduceMotion()
    var spins by remember { mutableIntStateOf(0) }
    val spin by animateFloatAsState(spins * BADGE_SPIN, MaterialTheme.motionScheme.slowSpatialSpec())
    val drift =
        if (reduceMotion) {
            0f
        } else {
            val turning = rememberInfiniteTransition()
            val angle by turning.animateFloat(0f, FULL_TURN, infiniteRepeatable(tween(BADGE_TURN_MILLIS, easing = LinearEasing)))
            angle
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding).testTag(CLOUD_PLAN_BETA_TAG),
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(BADGE_SIZE)
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .clickableButton {
                        spins++
                        haptics.detentTick()
                    }.clearAndSetSemantics { },
        ) {
            Box(
                Modifier
                    .size(BADGE_SIZE)
                    .graphicsLayer { rotationZ = drift + spin }
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .background(colors.tertiary),
            )
            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = colors.onTertiary, modifier = Modifier.size(BADGE_ICON_SIZE))
        }
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(
                stringResource(Res.string.cloud_plan_beta_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.headingText(),
            )
            Text(
                stringResource(Res.string.cloud_plan_beta_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Notice(
    message: String,
    action: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    isError: Boolean = false,
    messageTag: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    MaterialCard(
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        containerColor = if (isError) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (isError) colors.onErrorContainer else colors.onSurface,
        contentPadding = Spacing.sm,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(start = Spacing.md, top = Spacing.sm, bottom = Spacing.sm)
                        .then(if (messageTag != null) Modifier.testTag(messageTag) else Modifier),
            )
            TextButton(onClick = onAction, enabled = enabled, shapes = ButtonDefaults.shapes()) {
                Text(action, color = if (isError) colors.onErrorContainer else colors.primary)
            }
        }
    }
}

private const val BADGE_SPIN = 120f
private const val FULL_TURN = 360f
private const val BADGE_TURN_MILLIS = 48_000
private val BADGE_SIZE = 72.dp
private val BADGE_ICON_SIZE = 30.dp
private const val PERCENT = 100L
