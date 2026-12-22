@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.launch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import app.logdate.client.media.ManagedMediaImporter
import org.koin.compose.koinInject

/** The copy is left to the caller: a rotation recreates this composition and would cancel it here. */
@Composable
actual fun rememberSystemPhotoPicker(
    onPhoto: (PickedPhoto) -> Unit,
    onCancel: () -> Unit,
    onError: () -> Unit,
): (() -> Unit)? {
    val importer: ManagedMediaImporter = koinInject()
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    val currentOnCancel by rememberUpdatedState(onCancel)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) {
                currentOnCancel()
                return@rememberLauncherForActivityResult
            }
            currentOnPhoto(pickedPhoto(importer, uri.toString()))
        }
    return remember(launcher) {
        { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}
