@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import app.logdate.feature.print.address.MailingAddress
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException

@Composable
internal actual fun rememberFileSaver(onChosen: (write: suspend (ByteArray) -> Boolean) -> Unit): ((fileName: String) -> Unit)? {
    val callback by rememberUpdatedState(onChosen)
    return remember {
        { fileName ->
            val dialog =
                FileDialog(null as Frame?, "", FileDialog.SAVE).apply {
                    file = fileName
                    isVisible = true
                }
            dialog.file?.let { chosen -> callback { bytes -> write(File(dialog.directory, chosen), bytes) } }
        }
    }
}

private suspend fun write(
    file: File,
    bytes: ByteArray,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            file.writeBytes(bytes)
            true
        } catch (e: IOException) {
            Napier.e("Could not write the print file", e)
            false
        }
    }

@Composable
internal actual fun rememberAddressPicker(onPicked: (MailingAddress?) -> Unit): (() -> Unit)? = null
