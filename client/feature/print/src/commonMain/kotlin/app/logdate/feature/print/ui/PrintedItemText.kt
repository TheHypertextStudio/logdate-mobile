package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PrintedItem
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_book_to
import logdate.client.feature.print.generated.resources.print_books_and_pages
import logdate.client.feature.print.generated.resources.print_books_to
import logdate.client.feature.print.generated.resources.print_mails_on
import logdate.client.feature.print.generated.resources.print_postage_label
import logdate.client.feature.print.generated.resources.print_postcard_to
import logdate.client.feature.print.generated.resources.print_postcards
import logdate.client.feature.print.generated.resources.print_postcards_to
import logdate.client.feature.print.generated.resources.print_privacy
import logdate.client.feature.print.generated.resources.print_privacy_book
import logdate.client.feature.print.generated.resources.print_privacy_stickers
import logdate.client.feature.print.generated.resources.print_returned
import logdate.client.feature.print.generated.resources.print_returned_book
import logdate.client.feature.print.generated.resources.print_returned_sheet
import logdate.client.feature.print.generated.resources.print_sheet_to
import logdate.client.feature.print.generated.resources.print_sheets
import logdate.client.feature.print.generated.resources.print_sheets_and_stickers
import logdate.client.feature.print.generated.resources.print_sheets_to
import logdate.client.feature.print.generated.resources.print_shipping_label
import logdate.client.feature.print.generated.resources.print_ships_on
import logdate.client.feature.print.generated.resources.print_stickers
import logdate.client.feature.print.generated.resources.print_track_mailed
import logdate.client.feature.print.generated.resources.print_track_shipped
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

        is PrintedItem.Stickers -> {
            if (only != null) {
                stringResource(Res.string.print_sheet_to, only.shortName)
            } else {
                stringResource(Res.string.print_sheets_to, recipients.size)
            }
        }

        is PrintedItem.Book -> {
            if (only != null) {
                stringResource(Res.string.print_book_to, only.shortName)
            } else {
                stringResource(Res.string.print_books_to, recipients.size)
            }
        }
    }
}

/** How many of what [people] people get, for the line with the price. */
@Composable
internal fun PrintedItem.contents(people: Int): String =
    when (this) {
        is PrintedItem.Postcard -> {
            pluralStringResource(Res.plurals.print_postcards, people, people)
        }

        is PrintedItem.Stickers -> {
            val sheets = sheet.sheets.size * people
            val stickers = sheet.items.size * people
            stringResource(
                Res.string.print_sheets_and_stickers,
                pluralStringResource(Res.plurals.print_sheets, sheets, sheets),
                pluralStringResource(Res.plurals.print_stickers, stickers, stickers),
            )
        }

        is PrintedItem.Book -> {
            pluralStringResource(Res.plurals.print_books_and_pages, people, people, book.pages.size)
        }
    }

/** What sending it is called. */
internal val PrintedItem.shippingLabel: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_postage_label
            is PrintedItem.Stickers, is PrintedItem.Book -> Res.string.print_shipping_label
        }

/** Who prints it and what they get to see. Takes the printer's name and how many days it keeps the files. */
internal val PrintedItem.privacyNote: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_privacy
            is PrintedItem.Stickers -> Res.string.print_privacy_stickers
            is PrintedItem.Book -> Res.string.print_privacy_book
        }

/** Says that it came back. Takes the name of whoever it was for. */
internal val PrintedItem.returnedTitle: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_returned
            is PrintedItem.Stickers -> Res.string.print_returned_sheet
            is PrintedItem.Book -> Res.string.print_returned_book
        }

/** The day it leaves the printer, as a sentence. Takes the day. */
internal val PrintedItem.leavesOn: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_mails_on
            is PrintedItem.Stickers, is PrintedItem.Book -> Res.string.print_ships_on
        }

/** The step where it leaves the printer. A card is mailed as it is, anything else goes in a parcel. */
internal val PrintedItem.leftStep: StringResource
    get() =
        when (this) {
            is PrintedItem.Postcard -> Res.string.print_track_mailed
            is PrintedItem.Stickers, is PrintedItem.Book -> Res.string.print_track_shipped
        }
