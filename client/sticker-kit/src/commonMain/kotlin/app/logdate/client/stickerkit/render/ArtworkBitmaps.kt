package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.request.ImageRequest

/** Requests a bitmap the CPU can read: Android hardware bitmaps cannot be sampled for alpha or drawn into a software canvas. */
internal expect fun ImageRequest.Builder.forPixelAccess(): ImageRequest.Builder

internal expect fun Image.toArtworkBitmap(): ImageBitmap
