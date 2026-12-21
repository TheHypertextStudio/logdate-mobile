package app.logdate.feature.rewind.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/**
 * Deterministic spatial placement for cards behind the active memory in the Rewind stack.
 *
 * Uses an FNV-1a 64-bit hash of [frontId] so each foreground card picks a stable, distinct
 * peeking arrangement for its two rear neighbors without jittering across recompositions.
 */
internal object RewindStackPlacement {
    private const val FNV_OFFSET_BASIS = 14_695_981_039_346_656_037uL
    private const val FNV_PRIME = 1_099_511_628_211uL

    fun scale(depth: Int): Float =
        when (depth) {
            0 -> 1.0f
            1 -> 0.96f
            2 -> 0.93f
            else -> (1.0f - depth * 0.035f).coerceAtLeast(0.85f)
        }

    fun offset(
        frontId: String,
        depth: Int,
        front: Size,
        card: Size,
        scale: Float = scale(depth),
    ): Offset {
        if (depth <= 0) return Offset.Zero
        val seed =
            frontId.encodeToByteArray().fold(FNV_OFFSET_BASIS) { hash, byte ->
                (hash xor byte.toUByte().toULong()) * FNV_PRIME
            }
        val alternate = if (depth % 2 == 0) -1f else 1f
        val horizontal = (if ((seed and 1uL) == 0uL) -1f else 1f) * alternate
        val vertical = (if ((seed and 16uL) == 0uL) -1f else 1f) * alternate
        val arrangement = ((seed shr 5) % 3uL).toInt()
        val verticalSpread = arrangement == 1 || (arrangement == 2 && depth % 2 == 0)
        val xPeek = ((if (verticalSpread) 56f else 96f) + ((seed shr (depth + 1)) % 33uL).toFloat()) * scale
        val yPeek = ((if (verticalSpread) 76f else 40f) + ((seed shr (depth + 3)) % 29uL).toFloat()) * scale
        return Offset(
            x = horizontal * ((front.width - card.width * scale) / 2f + xPeek),
            y = vertical * ((front.height - card.height * scale) / 2f + yPeek),
        )
    }
}
