@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import app.logdate.feature.print.address.MailingAddress

/** Printing is offered on Android only for now. */
@Composable
internal actual fun rememberFileSaver(onChosen: (write: suspend (ByteArray) -> Boolean) -> Unit): ((fileName: String) -> Unit)? = null

@Composable
internal actual fun rememberAddressPicker(onPicked: (MailingAddress?) -> Unit): (() -> Unit)? = null
