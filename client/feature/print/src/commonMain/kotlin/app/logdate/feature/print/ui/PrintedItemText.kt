package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PrintedItem
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_postage_label
import logdate.client.feature.print.generated.resources.print_postcard_to
import logdate.client.feature.print.generated.resources.print_postcards
import logdate.client.feature.print.generated.resources.print_postcards_to
import logdate.client.feature.print.generated.resources.print_privacy
import logdate.client.feature.print.generated.resources.print_returned
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What an order is called, such as "Postcard to Ana". */
@Composable
internal fun PrintedItem.title(recipients: List<MailingAddress>): String {
    val only = recipients.singleOrNull()
    return when (this) {
        is PrintedItem.Postcard -> {
            if (only != null) {
                stringResource(Res.string.print_postcard_to, only.shortName)
            } else {
                stringResource(Res.string.print_postcards_to, recipients.size)
            }
        }
    }
}

/** How many of what [people] people get, for the line with the price. */
@Composable
internal fun PrintedItem.contents(people: Int): String =
    when (this) {
        is PrintedItem.Postcard -> pluralStringResource(Res.plurals.print_postcards, people, people)
    }

/** What sending it is called. */
internal val PrintedItem.shippingLabel: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_postage_label
        }

/** Who prints it and what they get to see. Takes the printer's name and how many days it keeps the files. */
internal val PrintedItem.privacyNote: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_privacy
        }

/** Says that it came back. Takes the name of whoever it was for. */
internal val PrintedItem.returnedTitle: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_returned
        }
