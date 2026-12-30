@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.core.settings.ui.formatByteSize
import app.logdate.shared.model.BillingInterval
import app.logdate.shared.model.PlanOption
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsDestructiveItem
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.cloud_plan_action_bill_monthly
import logdate.client.feature.core.generated.resources.cloud_plan_action_bill_yearly
import logdate.client.feature.core.generated.resources.cloud_plan_action_subscribe
import logdate.client.feature.core.generated.resources.cloud_plan_action_upgrade
import logdate.client.feature.core.generated.resources.cloud_plan_cancel
import logdate.client.feature.core.generated.resources.cloud_plan_extra_in_use
import logdate.client.feature.core.generated.resources.cloud_plan_extra_in_use_priced
import logdate.client.feature.core.generated.resources.cloud_plan_extra_storage
import logdate.client.feature.core.generated.resources.cloud_plan_extra_storage_priced
import logdate.client.feature.core.generated.resources.cloud_plan_interval_monthly
import logdate.client.feature.core.generated.resources.cloud_plan_interval_yearly
import logdate.client.feature.core.generated.resources.cloud_plan_keep
import logdate.client.feature.core.generated.resources.cloud_plan_not_on_sale
import logdate.client.feature.core.generated.resources.cloud_plan_payment_details
import logdate.client.feature.core.generated.resources.cloud_plan_payment_details_description
import logdate.client.feature.core.generated.resources.cloud_plan_section_billing
import logdate.client.feature.core.generated.resources.cloud_plan_section_less
import logdate.client.feature.core.generated.resources.cloud_plan_section_more
import logdate.client.feature.core.generated.resources.cloud_plan_status_ends
import logdate.client.feature.core.generated.resources.cloud_plan_status_renews_no_price
import logdate.client.feature.core.generated.resources.cloud_plan_storage_included
import logdate.client.feature.core.generated.resources.cloud_plan_storage_unlimited
import logdate.client.feature.core.generated.resources.cloud_plan_switch_confirm
import org.jetbrains.compose.resources.stringResource

/** A paid plan that is still renewing can be cancelled, where the server can carry that out. */
private val CloudPlanUiState.Ready.canCancel: Boolean
    get() = isPaying && !isEnding && subscription.purchasesAvailable

@Composable
internal fun Offers(
    state: CloudPlanUiState.Ready,
    offers: List<PlanOption>,
    onSelectInterval: (BillingInterval) -> Unit,
    onAction: (PlanOption, PlanAction) -> Unit,
) {
    val current = if (state.subscription.planId == null) 0L else state.subscription.storageIncludedBytes ?: Long.MAX_VALUE
    val isMore = offers.all { (it.storageBytesLimit ?: Long.MAX_VALUE) > current }
    val choosesInterval = offers.offerBothIntervals() && offers.any { state.actionFor(it) != PlanAction.None }
    val intervalChoice: @Composable (Modifier) -> Unit = { modifier ->
        IntervalChoice(selected = state.interval, onSelect = onSelectInterval, enabled = !state.working, modifier = modifier)
    }
    Column(
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionHeaderGap),
    ) {
        Text(
            text = stringResource(if (isMore) Res.string.cloud_plan_section_more else Res.string.cloud_plan_section_less),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = Spacing.xs).headingText(),
        )
        MaterialCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentPadding = SettingsDefaults.CardPadding) {
            val sharedChoice = choosesInterval && offers.size > 1
            if (sharedChoice) intervalChoice(Modifier)
            offers.forEachIndexed { index, plan ->
                val action = state.actionFor(plan)
                Offer(
                    plan = plan,
                    state = state,
                    action = action,
                    isMore = isMore,
                    onAction = { onAction(plan, action) },
                    intervalChoice = intervalChoice.takeIf { choosesInterval && !sharedChoice },
                    modifier = Modifier.padding(top = if (index > 0 || sharedChoice) Spacing.xl else 0.dp),
                )
            }
        }
    }
}

@Composable
private fun IntervalChoice(
    selected: BillingInterval,
    onSelect: (BillingInterval) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        BillingInterval.entries.forEachIndexed { index, interval ->
            ToggleButton(
                checked = selected == interval,
                onCheckedChange = { onSelect(interval) },
                enabled = enabled,
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                shapes =
                    if (index == 0) {
                        ButtonGroupDefaults.connectedLeadingButtonShapes()
                    } else {
                        ButtonGroupDefaults.connectedTrailingButtonShapes()
                    },
            ) {
                Text(
                    stringResource(
                        when (interval) {
                            BillingInterval.MONTH -> Res.string.cloud_plan_interval_monthly
                            BillingInterval.YEAR -> Res.string.cloud_plan_interval_yearly
                        },
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Offer(
    plan: PlanOption,
    state: CloudPlanUiState.Ready,
    action: PlanAction,
    isMore: Boolean,
    onAction: () -> Unit,
    intervalChoice: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.testTag(cloudPlanCardTag(plan.id))) {
        Text(plan.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.headingText())
        Text(
            text =
                plan.storageBytesLimit?.let { stringResource(Res.string.cloud_plan_storage_included, formatByteSize(it)) }
                    ?: stringResource(Res.string.cloud_plan_storage_unlimited),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        Presence(value = plan.extraStorage) { extra ->
            val step = formatByteSize(extra.stepBytes)
            Text(
                text =
                    extra.monthlyPrice?.let { stringResource(Res.string.cloud_plan_extra_storage_priced, it.formatted(), step) }
                        ?: stringResource(Res.string.cloud_plan_extra_storage, step),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        intervalChoice?.invoke(Modifier.padding(top = Spacing.lg))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = priceLine(plan, state).orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            val buttonModifier = Modifier.testTag(cloudPlanActionTag(plan.id))
            val button =
                when (action) {
                    PlanAction.Buy -> OfferButton.BUY
                    PlanAction.Switch -> if (isMore) OfferButton.UPGRADE else OfferButton.SWITCH
                    is PlanAction.BillAt, PlanAction.None -> null
                }
            Presence(value = button, axis = PresenceAxis.Horizontal) { shownButton ->
                ContentSwap(targetState = shownButton, label = "cloud_plan_offer_button") { kind ->
                    when (kind) {
                        OfferButton.BUY -> {
                            Button(
                                onClick = onAction,
                                enabled = !state.working,
                                modifier = buttonModifier,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(
                                    stringResource(
                                        if (state.subscription.planId == null) {
                                            Res.string.cloud_plan_action_subscribe
                                        } else {
                                            Res.string.cloud_plan_action_upgrade
                                        },
                                    ),
                                )
                            }
                        }

                        OfferButton.UPGRADE -> {
                            Button(
                                onClick = onAction,
                                enabled = !state.working,
                                modifier = buttonModifier,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(Res.string.cloud_plan_action_upgrade))
                            }
                        }

                        OfferButton.SWITCH -> {
                            FilledTonalButton(
                                onClick = onAction,
                                enabled = !state.working,
                                modifier = buttonModifier,
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.cloud_plan_switch_confirm)) }
                        }
                    }
                }
            }
        }
    }
}

private enum class OfferButton { BUY, UPGRADE, SWITCH }

@Composable
internal fun Billing(
    state: CloudPlanUiState.Ready,
    actions: CloudPlanActions,
    onBillAt: (PlanOption, BillingInterval) -> Unit,
    onCancel: () -> Unit,
) {
    val subscription = state.subscription
    val plan = state.plans.firstOrNull { it.id == subscription.planId }
    val canKeep = state.isEnding && subscription.purchasesAvailable
    val ends = subscription.endsAtEpochSeconds?.let { stringResource(Res.string.cloud_plan_status_ends, dateText(it)) }
    val renews = subscription.renewsAtEpochSeconds?.let { stringResource(Res.string.cloud_plan_status_renews_no_price, dateText(it)) }
    val otherInterval = BillingInterval.entries.firstOrNull { it != subscription.interval }
    val billOther =
        if (plan != null && otherInterval != null && state.copy(interval = otherInterval).actionFor(plan) is PlanAction.BillAt) {
            plan.priceFor(otherInterval)
        } else {
            null
        }
    val extraBytes = (plan?.extraStorage?.stepBytes ?: 0L) * subscription.extraStorageSteps
    val extraPrice = plan?.extraStorage?.monthlyPrice
    val facts =
        listOfNotNull(
            ends ?: renews,
            when {
                extraBytes <= 0 -> {
                    null
                }

                extraPrice != null -> {
                    stringResource(
                        Res.string.cloud_plan_extra_in_use_priced,
                        formatByteSize(extraBytes),
                        formatMoney(extraPrice.amountMinor * subscription.extraStorageSteps, extraPrice.currency),
                    )
                }

                else -> {
                    stringResource(Res.string.cloud_plan_extra_in_use, formatByteSize(extraBytes))
                }
            },
        )
    Column(
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionHeaderGap),
    ) {
        Column(modifier = Modifier.padding(horizontal = Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = stringResource(Res.string.cloud_plan_section_billing),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.headingText(),
            )
            facts.forEach { fact ->
                Text(fact, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        MaterialContainer {
            Presence(visible = canKeep) {
                SimpleSettingsItem(
                    title = stringResource(Res.string.cloud_plan_keep),
                    description = null,
                    onClick = actions.onKeep,
                    enabled = !state.working,
                    action = {},
                )
            }
            Presence(visible = subscription.paymentDetailsAvailable) {
                SettingsNavigationItem(
                    title = stringResource(Res.string.cloud_plan_payment_details),
                    description = stringResource(Res.string.cloud_plan_payment_details_description),
                    onClick = actions.onPaymentDetails,
                    enabled = !state.working,
                )
            }
            val billOtherChoice =
                if (plan != null && otherInterval != null && billOther != null) Triple(plan, otherInterval, billOther) else null
            Presence(value = billOtherChoice) { (billPlan, billInterval, billPrice) ->
                SimpleSettingsItem(
                    title = stringResource(billInterval.billActionLabel()),
                    description = priceText(billPrice.formatted(), billInterval),
                    onClick = { onBillAt(billPlan, billInterval) },
                    enabled = !state.working,
                    action = {},
                )
            }
            Presence(visible = state.canCancel) {
                SettingsDestructiveItem(
                    title = stringResource(Res.string.cloud_plan_cancel),
                    onClick = onCancel,
                    enabled = !state.working,
                )
            }
        }
    }
}

private fun BillingInterval.billActionLabel() =
    when (this) {
        BillingInterval.MONTH -> Res.string.cloud_plan_action_bill_monthly
        BillingInterval.YEAR -> Res.string.cloud_plan_action_bill_yearly
    }

@Composable
private fun priceLine(
    plan: PlanOption,
    state: CloudPlanUiState.Ready,
): String? {
    val price = (plan.priceFor(state.interval) ?: plan.prices.firstOrNull())?.let { priceText(it.formatted(), it.interval) }
    val notOnSale = stringResource(Res.string.cloud_plan_not_on_sale)
    return when {
        price == null && plan.onSale -> null
        price == null -> notOnSale
        plan.onSale -> price
        else -> "$price\u2003$notOnSale"
    }
}
