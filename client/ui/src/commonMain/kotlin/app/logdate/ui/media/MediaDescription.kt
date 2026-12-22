package app.logdate.ui.media

import androidx.compose.runtime.Composable
import app.logdate.ui.common.formatting.dateAndClockTime
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.cd_timeline_photo
import logdate.client.ui.generated.resources.cd_timeline_video
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * What a screen reader says for a photo or video: its kind, the person's own words, and when it was
 * taken, such as "Photo, Sunset at the lake, Jun 4, 8:12 PM".
 *
 * Use it for every picture a person can open or pick, so that no two pictures sound the same. Never
 * read out a file name.
 */
@Composable
fun mediaDescription(
    isVideo: Boolean,
    words: String? = null,
    capturedAt: Instant? = null,
): String =
    listOfNotNull(
        stringResource(if (isVideo) Res.string.cd_timeline_video else Res.string.cd_timeline_photo),
        words?.trim()?.ifEmpty { null },
        capturedAt?.dateAndClockTime(),
    ).joinToString(", ")
