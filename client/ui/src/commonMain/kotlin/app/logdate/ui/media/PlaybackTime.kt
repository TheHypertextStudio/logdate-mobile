package app.logdate.ui.media

/**
 * A recording's length or position as people read it on a player: `0:42`, `12:05` or `1:02:03`.
 *
 * Every recording and video in LogDate shows its time this way. A negative time reads `0:00`.
 */
fun formatPlaybackTime(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0) / 1_000
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds / 60 % 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}
