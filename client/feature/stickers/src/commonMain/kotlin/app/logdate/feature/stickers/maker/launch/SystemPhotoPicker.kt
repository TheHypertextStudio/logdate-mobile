@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.launch

import androidx.compose.runtime.Composable

/**
 * A photo the system picker handed over, not yet copied into LogDate's media. [copy] makes the
 * LogDate-managed copy and returns its URI, or null when the photo could not be copied (logged), so
 * the sticker's source still opens after the picker's temporary access ends.
 */
fun interface PickedPhoto {
    suspend fun copy(): String?
}

/**
 * A launcher for the system photo picker, or null where stickers are not made (desktop).
 *
 * [onPhoto] receives the chosen photo uncopied, so the caller runs the copy in a scope that outlives
 * this composition, such as its view model's. [onCancel] runs when nothing was chosen and [onError]
 * when the picker could not be shown.
 */
@Composable
expect fun rememberSystemPhotoPicker(
    onPhoto: (PickedPhoto) -> Unit,
    onCancel: () -> Unit,
    onError: () -> Unit,
): (() -> Unit)?
