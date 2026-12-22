package app.logdate.ui.media

import androidx.compose.runtime.Composable
import app.logdate.ui.common.formatting.dateAndClockTime
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.cd_timeline_photo
import logdate.client.ui.generated.resources.cd_timeline_video
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * What a screen reader says for a photo or video: its kind, what it shows ([altText]), what the person
 * wrote about it ([caption]), and when it was taken, such as "Photo, Sunset at the lake, Jun 4, 8:12 PM".
 * Leave [caption] out where the caption is also on screen as text, so it isn't read twice.
 *
 * Use it for every picture a person can open or pick, so that no two pictures sound the same. Never
 * read out a file name.
 */
@Composable
fun mediaDescription(
    isVideo: Boolean,
    altText: String = "",
    caption: String = "",
    capturedAt: Instant? = null,
): String =
    listOfNotNull(
        stringResource(if (isVideo) Res.string.cd_timeline_video else Res.string.cd_timeline_photo),
        spokenMediaWords(altText, caption).ifEmpty { null },
        capturedAt?.dateAndClockTime(),
    ).joinToString(", ")

/** What a photo or video shows, then its caption, as one phrase. Empty when it has neither. */
fun spokenMediaWords(
    altText: String,
    caption: String,
): String =
    listOf(altText, caption)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(". ") { it.trimEnd('.') }
