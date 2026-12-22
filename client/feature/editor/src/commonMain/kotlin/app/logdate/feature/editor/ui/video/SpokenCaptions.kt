@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import app.logdate.client.media.video.VideoCaptionState
import app.logdate.client.media.video.at
import app.logdate.ui.common.clickableButton
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.video_captions_failed
import logdate.client.feature.editor.generated.resources.video_captions_no_speech
import logdate.client.feature.editor.generated.resources.video_captions_writing
import org.jetbrains.compose.resources.stringResource

/** How someone asked their phone to draw captions. Unspecified colors use the media shade. */
internal data class CaptionLook(
    val ink: Color = Color.Unspecified,
    val background: Color = Color.Unspecified,
    val textScale: Float = 1f,
)

/**
 * Height the host covers along the bottom of the player, such as the caption someone wrote on the clip.
 * What is said in the video is shown above it.
 */
internal val LocalVideoPlayerBottomInset = compositionLocalOf<Dp> { 0.dp }

/**
 * A [player] with the host's own [caption] laid over its bottom edge. The caption spans the clip
 * without widening it, and what is said in the video moves up to clear it.
 */
@Composable
internal fun CaptionedPlayer(
    player: @Composable () -> Unit,
    caption: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var captionHeight by remember { mutableStateOf(0.dp) }
    Box(modifier) {
        CompositionLocalProvider(LocalVideoPlayerBottomInset provides captionHeight, content = player)
        Box(Modifier.matchParentSize()) {
            Box(Modifier.align(Alignment.BottomStart).onSizeChanged { captionHeight = with(density) { it.height.toDp() } }) {
                caption()
            }
        }
    }
}

/**
 * What is being said at [positionMs], on its own shade over the bottom of the video.
 *
 * It also says when the captions are still being written, when nobody speaks in the video, and offers
 * another try when writing them failed.
 */
@Composable
internal fun SpokenCaptions(
    state: VideoCaptionState,
    positionMs: Long,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    look: CaptionLook = CaptionLook(),
) {
    val line: SpokenLine? =
        when (state) {
            VideoCaptionState.Off -> null
            VideoCaptionState.Writing -> SpokenLine(stringResource(Res.string.video_captions_writing))
            VideoCaptionState.NoSpeech -> SpokenLine(stringResource(Res.string.video_captions_no_speech))
            VideoCaptionState.Failed -> SpokenLine(stringResource(Res.string.video_captions_failed), canRetry = true)
            is VideoCaptionState.Ready -> state.captions.at(positionMs)?.let { SpokenLine(it.text) }
        }
    Box(
        modifier.fillMaxSize().padding(horizontal = Spacing.sm).padding(bottom = LocalVideoPlayerBottomInset.current + Spacing.sm),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Presence(value = line, axis = PresenceAxis.None) { shown ->
            val style = MaterialTheme.typography.bodyMedium
            Text(
                text = shown.text,
                color = look.ink.takeOrElse { MaterialTheme.colorScheme.onMediaScrim },
                style =
                    style.copy(
                        fontSize = look.textScale * style.fontSize,
                        lineHeight = look.textScale * style.lineHeight,
                        // Even lines are easier to read at a glance than a full line and one last word.
                        lineBreak = LineBreak.Heading,
                    ),
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .background(
                            look.background.takeOrElse { MaterialTheme.colorScheme.mediaScrim },
                            RoundedCornerShape(Spacing.xs),
                        ).then(
                            if (shown.canRetry) {
                                Modifier.clickableButton(onClick = onRetry).heightIn(min = 48.dp).wrapContentHeight()
                            } else {
                                Modifier
                            },
                        ).padding(horizontal = Spacing.sm, vertical = 2.dp)
                        .testTag(SPOKEN_CAPTION_TAG),
            )
        }
    }
}

private data class SpokenLine(
    val text: String,
    val canRetry: Boolean = false,
)

internal const val SPOKEN_CAPTION_TAG = "VideoPlayer.SpokenCaption"
