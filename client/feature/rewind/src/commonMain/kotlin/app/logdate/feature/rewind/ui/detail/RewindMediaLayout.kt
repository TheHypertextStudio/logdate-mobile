package app.logdate.feature.rewind.ui.detail

/** Pixel geometry for the complete media object, including its paper border and caption chin. */
internal data class RewindMediaLayout(
    val width: Float,
    val height: Float,
    val headerHeight: Float,
    val frameInset: Float,
    val mediaWidth: Float,
    val mediaHeight: Float,
    val captionHeight: Float,
)

/** Fit the complete instant-print or bare photo object as in Apple RewindBlockLayout. */
internal fun resolveRewindMediaLayout(
    availableWidth: Float,
    availableHeight: Float,
    preferredMediaAspectRatio: Float,
    headerHeight: Float,
    minFrameInset: Float,
    maxFrameInset: Float,
    minimumReadableWidth: Float,
    hasCaption: Boolean,
    measureCaption: (Float) -> Float,
): RewindMediaLayout {
    val heightLimit = availableHeight.coerceAtLeast(1f)
    val header = headerHeight.coerceIn(0f, heightLimit)
    val aspect = preferredMediaAspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1.5f
    if (!hasCaption) return resolveBarePictureLayout(availableWidth.coerceAtLeast(1f), heightLimit, header, aspect)
    val minimumWidth = minOf(availableWidth.coerceAtLeast(1f), minimumReadableWidth.coerceAtLeast(1f))
    var width = availableWidth.coerceAtLeast(1f)
    var frameInset = 0f
    var caption = 0f
    var mediaWidth = width
    var media = 0f
    repeat(200) {
        frameInset = if (hasCaption) (width * 0.03f).coerceIn(minFrameInset, maxFrameInset) else 0f
        mediaWidth = (width - frameInset * 2f).coerceAtLeast(1f)
        caption =
            if (hasCaption) {
                val desiredCaption = measureCaption(mediaWidth) + frameInset * 2f
                minOf(
                    heightLimit * 0.32f,
                    (heightLimit - header - frameInset).coerceAtLeast(0f),
                    maxOf(width * 0.12f, desiredCaption),
                )
            } else {
                0f
            }
        media = mediaWidth / aspect
        if (header + frameInset + media + caption <= heightLimit || width <= minimumWidth) {
            media = minOf(media, (heightLimit - header - frameInset - caption).coerceAtLeast(0f))
            return RewindMediaLayout(
                width = width,
                height = header + frameInset + media + caption,
                headerHeight = header,
                frameInset = frameInset,
                mediaWidth = mediaWidth,
                mediaHeight = media,
                captionHeight = caption,
            )
        }
        width = (width * 0.96f).coerceAtLeast(minimumWidth)
    }
    return RewindMediaLayout(
        width = width,
        height = heightLimit,
        headerHeight = header,
        frameInset = frameInset,
        mediaWidth = mediaWidth,
        mediaHeight = media.coerceAtMost((heightLimit - header - frameInset - caption).coerceAtLeast(0f)),
        captionHeight = caption,
    )
}

/** Only the picture shows, so its own shape decides the size and nothing is left over beside it. */
private fun resolveBarePictureLayout(
    availableWidth: Float,
    heightLimit: Float,
    header: Float,
    aspect: Float,
): RewindMediaLayout {
    val width = minOf(availableWidth, (heightLimit - header).coerceAtLeast(0f) * aspect)
    val height = width / aspect
    return RewindMediaLayout(
        width = width,
        height = header + height,
        headerHeight = header,
        frameInset = 0f,
        mediaWidth = width,
        mediaHeight = height,
        captionHeight = 0f,
    )
}
