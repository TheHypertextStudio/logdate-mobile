package app.logdate.ui.permissions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.logdate.client.text.UiText
import app.logdate.ui.common.AlertDialog
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.background_location_disclosure
import logdate.client.ui.generated.resources.background_location_disclosure_title
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_continue
import org.jetbrains.compose.resources.stringResource

/**
 * What LogDate does with location in the background.
 *
 * Google Play requires this text to appear before any system prompt or settings screen that can
 * grant location access, because the Android app declares background location.
 */
val backgroundLocationDisclosure: UiText = UiText.Resource(Res.string.background_location_disclosure)

/**
 * Returns an action that explains background location and runs [onRequest] only after the person
 * chooses Continue. Cancelling or dismissing the explanation runs nothing, and the next call
 * explains again.
 */
@Composable
fun rememberDisclosedLocationRequest(onRequest: () -> Unit): () -> Unit {
    var awaitingConfirmation by rememberSaveable { mutableStateOf(false) }
    val currentRequest by rememberUpdatedState(onRequest)

    if (awaitingConfirmation) {
        AlertDialog(
            onDismissRequest = { awaitingConfirmation = false },
            title = { Text(stringResource(Res.string.background_location_disclosure_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(Res.string.background_location_disclosure))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // A second tap can arrive before the dialog leaves; it must not ask twice.
                    if (awaitingConfirmation) {
                        awaitingConfirmation = false
                        currentRequest()
                    }
                }) { Text(stringResource(Res.string.common_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { awaitingConfirmation = false }) {
                    Text(stringResource(Res.string.common_cancel))
                }
            },
        )
    }

    return { awaitingConfirmation = true }
}
