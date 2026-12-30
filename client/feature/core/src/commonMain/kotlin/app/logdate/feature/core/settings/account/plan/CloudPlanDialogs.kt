@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.plan

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.client.domain.account.CloudPlanProblem
import app.logdate.feature.core.settings.ui.formatByteSize
import app.logdate.shared.model.BillingInterval
import app.logdate.shared.model.PlanPrice
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.cloud_plan_bill_confirm
import logdate.client.feature.core.generated.resources.cloud_plan_bill_title_monthly
import logdate.client.feature.core.generated.resources.cloud_plan_bill_title_yearly
import logdate.client.feature.core.generated.resources.cloud_plan_cancel
import logdate.client.feature.core.generated.resources.cloud_plan_cancel_body_free_after
import logdate.client.feature.core.generated.resources.cloud_plan_cancel_body_none_after
import logdate.client.feature.core.generated.resources.cloud_plan_cancel_title
import logdate.client.feature.core.generated.resources.cloud_plan_fallback_name
import logdate.client.feature.core.generated.resources.cloud_plan_keep
import logdate.client.feature.core.generated.resources.cloud_plan_not_now
import logdate.client.feature.core.generated.resources.cloud_plan_price_monthly
import logdate.client.feature.core.generated.resources.cloud_plan_price_yearly
import logdate.client.feature.core.generated.resources.cloud_plan_problem_included
import logdate.client.feature.core.generated.resources.cloud_plan_problem_no_billing
import logdate.client.feature.core.generated.resources.cloud_plan_problem_not_on_sale
import logdate.client.feature.core.generated.resources.cloud_plan_problem_offline
import logdate.client.feature.core.generated.resources.cloud_plan_problem_out_of_date
import logdate.client.feature.core.generated.resources.cloud_plan_problem_payments_down
import logdate.client.feature.core.generated.resources.cloud_plan_problem_signed_out
import logdate.client.feature.core.generated.resources.cloud_plan_problem_storage
import logdate.client.feature.core.generated.resources.cloud_plan_problem_unknown
import logdate.client.feature.core.generated.resources.cloud_plan_switch_body_down
import logdate.client.feature.core.generated.resources.cloud_plan_switch_body_up
import logdate.client.feature.core.generated.resources.cloud_plan_switch_confirm
import logdate.client.feature.core.generated.resources.cloud_plan_switch_title
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun priceText(
    amount: String,
    interval: BillingInterval,
): String =
    stringResource(
        when (interval) {
            BillingInterval.MONTH -> Res.string.cloud_plan_price_monthly
            BillingInterval.YEAR -> Res.string.cloud_plan_price_yearly
        },
        amount,
    )

@Composable
internal fun dateText(epochSeconds: Long): String =
    formatDateLocalized(Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(TimeZone.currentSystemDefault()).date)

@Composable
internal fun problemText(problem: CloudPlanProblem): String =
    when (problem) {
        CloudPlanProblem.SignedOut -> {
            stringResource(Res.string.cloud_plan_problem_signed_out)
        }

        CloudPlanProblem.NoBilling -> {
            stringResource(Res.string.cloud_plan_problem_no_billing)
        }

        CloudPlanProblem.NotOnSale -> {
            stringResource(Res.string.cloud_plan_problem_not_on_sale)
        }

        is CloudPlanProblem.StorageExceedsPlan -> {
            stringResource(Res.string.cloud_plan_problem_storage, formatByteSize(problem.usedBytes), formatByteSize(problem.includedBytes))
        }

        CloudPlanProblem.IncludedWithBeta -> {
            stringResource(Res.string.cloud_plan_problem_included)
        }

        CloudPlanProblem.OutOfDate -> {
            stringResource(Res.string.cloud_plan_problem_out_of_date)
        }

        CloudPlanProblem.PaymentProviderUnavailable -> {
            stringResource(Res.string.cloud_plan_problem_payments_down)
        }

        CloudPlanProblem.Offline -> {
            stringResource(Res.string.cloud_plan_problem_offline)
        }

        CloudPlanProblem.Unknown -> {
            stringResource(Res.string.cloud_plan_problem_unknown)
        }
    }

@Composable
internal fun ConfirmChange(
    change: PendingChange,
    state: CloudPlanUiState.Ready,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val subscription = state.subscription
    val currentPlan = state.plans.firstOrNull { it.id == subscription.planId }
    val currentName = currentPlan?.name ?: stringResource(Res.string.cloud_plan_fallback_name)
    val title: String
    val body: String
    val confirm: String
    val dismiss: String
    when (change) {
        is PendingChange.MoveTo, is PendingChange.Bill -> {
            val plan = if (change is PendingChange.MoveTo) change.plan else (change as PendingChange.Bill).plan
            val interval = if (change is PendingChange.Bill) change.interval else state.interval
            val newPrice = plan.priceFor(interval)
            val oldPrice = subscription.interval?.let { currentPlan?.priceFor(it) }
            val price = newPrice?.let { priceText(it.formatted(), interval) }.orEmpty()
            val costsMore = (newPrice?.perMonth() ?: 0L) > (oldPrice?.perMonth() ?: 0L)
            title =
                when (change) {
                    is PendingChange.MoveTo -> {
                        stringResource(Res.string.cloud_plan_switch_title, plan.name)
                    }

                    else -> {
                        stringResource(
                            if (interval == BillingInterval.YEAR) {
                                Res.string.cloud_plan_bill_title_yearly
                            } else {
                                Res.string.cloud_plan_bill_title_monthly
                            },
                        )
                    }
                }
            body = stringResource(if (costsMore) Res.string.cloud_plan_switch_body_up else Res.string.cloud_plan_switch_body_down, price)
            confirm =
                stringResource(
                    if (change is PendingChange.MoveTo) Res.string.cloud_plan_switch_confirm else Res.string.cloud_plan_bill_confirm,
                )
            dismiss = stringResource(Res.string.cloud_plan_not_now)
        }

        PendingChange.Cancel -> {
            val until = dateText(subscription.renewsAtEpochSeconds ?: subscription.endsAtEpochSeconds ?: 0L)
            title = stringResource(Res.string.cloud_plan_cancel_title, currentName)
            body =
                stringResource(
                    if (subscription.freePlanId != null) {
                        Res.string.cloud_plan_cancel_body_free_after
                    } else {
                        Res.string.cloud_plan_cancel_body_none_after
                    },
                    until,
                )
            confirm = stringResource(Res.string.cloud_plan_cancel)
            dismiss = stringResource(Res.string.cloud_plan_keep)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, modifier = Modifier.headingText()) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(dismiss) } },
    )
}

private const val MONTHS_PER_YEAR = 12

private fun PlanPrice.perMonth(): Long = if (interval == BillingInterval.YEAR) amountMinor / MONTHS_PER_YEAR else amountMinor
