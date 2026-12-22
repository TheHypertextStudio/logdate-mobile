package app.logdate.client.stickerkit

/**
 * A closed outline in normalized coordinates (0..1 of the artwork's width and height, may
 * extend past 0..1 by the outline width). [points] holds x0, y0, x1, y1, ... where x is
 * divided by the artwork's pixel width and y by its pixel height; the outline runs clockwise
 * on screen. An empty array means there is nothing to outline.
 */
class StickerOutline(
    val points: FloatArray,
)

internal val EmptyStickerOutline: StickerOutline = StickerOutline(FloatArray(0))
