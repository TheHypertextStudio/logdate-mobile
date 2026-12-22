package app.logdate.feature.stickers.vision

/** A Vision or Core Video failure. [code] is the `NSError` code, or -1 when Vision gave none. */
class VisionException(
    val code: Long,
    message: String,
) : Exception(message)
