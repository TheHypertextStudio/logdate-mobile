@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.launch

import androidx.compose.runtime.Composable

/** Desktop never makes stickers, so it offers no picker. */
@Composable
actual fun rememberSystemPhotoPicker(
    onPhoto: (PickedPhoto) -> Unit,
    onCancel: () -> Unit,
    onError: () -> Unit,
): (() -> Unit)? = null
