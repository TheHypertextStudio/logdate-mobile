@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import app.logdate.feature.print.address.MailingAddress

/**
 * Asks where to save a file, then hands [onChosen] a function that writes it there and returns
 * whether that worked. Nothing happens when the person changes their mind.
 *
 * @return a function that opens the system's save screen with a suggested file name, or null where
 *   there is none
 */
@Composable
internal expect fun rememberFileSaver(onChosen: (write: suspend (ByteArray) -> Boolean) -> Unit): ((fileName: String) -> Unit)?

/**
 * Lets someone pick one postal address from their contacts.
 *
 * LogDate gets the address they pick and nothing else, so it doesn't need access to contacts.
 *
 * @param onPicked receives the address, or null when it couldn't be read
 * @return a function that opens the system's contact picker, or null where there is none
 */
@Composable
internal expect fun rememberAddressPicker(onPicked: (MailingAddress?) -> Unit): (() -> Unit)?
