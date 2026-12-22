package app.logdate.feature.print.card

import coil3.request.ImageRequest
import coil3.request.allowHardware

internal actual fun ImageRequest.Builder.drawableIntoFile(): ImageRequest.Builder = allowHardware(false)
