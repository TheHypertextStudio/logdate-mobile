package app.logdate.feature.postcards.ui

import coil3.request.ImageRequest
import coil3.request.allowHardware

internal actual fun ImageRequest.Builder.readableByBitmapCanvas(): ImageRequest.Builder = allowHardware(false)
