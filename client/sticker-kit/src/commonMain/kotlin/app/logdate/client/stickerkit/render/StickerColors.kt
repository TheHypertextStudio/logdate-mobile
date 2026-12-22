package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.Color

private const val OPAQUE_ALPHA: Long = 0xFF000000L
private const val RGB_DIGITS = 6
private const val ARGB_DIGITS = 8

/** Parses `#RRGGBB` or `#AARRGGBB` (the leading # is optional); anything else gives [fallback]. */
internal fun parseStickerColor(
    hex: String?,
    fallback: Color,
): Color {
    val digits = hex?.removePrefix("#") ?: return fallback
    if (digits.isEmpty() || !digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return fallback
    val value = digits.toLongOrNull(radix = 16) ?: return fallback
    return when (digits.length) {
        RGB_DIGITS -> Color(OPAQUE_ALPHA or value)
        ARGB_DIGITS -> Color(value)
        else -> fallback
    }
}
