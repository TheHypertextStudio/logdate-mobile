package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Image
import coil3.request.ImageRequest
import coil3.toBitmap

internal actual fun ImageRequest.Builder.forPixelAccess(): ImageRequest.Builder = this

internal actual fun Image.toArtworkBitmap(): ImageBitmap = toBitmap().asComposeImageBitmap()
