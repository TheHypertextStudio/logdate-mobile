package app.logdate.client.stickerkit.render

import app.logdate.client.stickerkit.EmptyStickerOutline
import app.logdate.client.stickerkit.StickerOutline

/** An outline computed for the artwork [identity] at width bucket [bucket]; [outline] is null when computing it failed. */
internal class ComputedOutline(
    val identity: String,
    val bucket: Int,
    val outline: StickerOutline?,
)

/**
 * What to draw for the artwork [forIdentity] at width bucket [atBucket], which may still be
 * computing. Null means the placeholder: nothing has arrived, it is for other artwork, or computing
 * it failed.
 *
 * Layouts reserve room for the current bucket's width, so an outline from a narrower bucket still
 * fits and keeps showing until the new one lands. One from a wider bucket would overrun the
 * margin, so the sticker draws without its die-cut backing until the new outline arrives.
 */
internal fun ComputedOutline?.outlineToDraw(
    forIdentity: String,
    atBucket: Int,
): StickerOutline? {
    if (this == null || identity != forIdentity) return null
    val computed = outline ?: return null
    return if (bucket <= atBucket) computed else EmptyStickerOutline
}
