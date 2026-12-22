@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.feature.stickers.maker.PreparingStep
import app.logdate.feature.stickers.maker.StickerMakerState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import logdate.client.feature.stickers.generated.resources.Res
import logdate.client.feature.stickers.generated.resources.sticker_maker_choose_photo
import logdate.client.feature.stickers.generated.resources.sticker_maker_done
import logdate.client.feature.stickers.generated.resources.sticker_maker_downloading_detail
import logdate.client.feature.stickers.generated.resources.sticker_maker_make_another
import logdate.client.feature.stickers.generated.resources.sticker_maker_no_source
import logdate.client.feature.stickers.generated.resources.sticker_maker_print
import logdate.client.feature.stickers.generated.resources.sticker_maker_saved_title
import logdate.client.feature.stickers.generated.resources.sticker_maker_share
import logdate.client.feature.stickers.generated.resources.sticker_maker_start_body
import logdate.client.feature.stickers.generated.resources.sticker_maker_start_over
import logdate.client.feature.stickers.generated.resources.sticker_maker_start_title
import logdate.client.feature.stickers.generated.resources.sticker_maker_try_again
import org.jetbrains.compose.resources.stringResource

internal const val CHOOSE_PHOTO_TAG = "sticker_choose_photo"
internal const val RETRY_TAG = "sticker_retry"
internal const val START_OVER_TAG = "sticker_start_over"
internal const val DONE_TAG = "sticker_done"
internal const val SHARE_TAG = "sticker_share"

/** A centred title, body and actions: the start, progress, saved and failed states. */
@Composable
internal fun StickerMakerMessage(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
    top: (@Composable () -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = MESSAGE_MAX_WIDTH).verticalScroll(rememberScrollState()).padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        ) {
            top?.invoke()
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Presence(value = body) { shown ->
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(top = Spacing.sm),
                verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
                content = actions,
            )
        }
    }
}

@Composable
internal fun StickerMakerStartContent(onChoosePhoto: (() -> Unit)?) {
    StickerMakerMessage(
        title = stringResource(Res.string.sticker_maker_start_title),
        body = stringResource(if (onChoosePhoto != null) Res.string.sticker_maker_start_body else Res.string.sticker_maker_no_source),
    ) {
        Presence(value = onChoosePhoto) { choose ->
            Button(onClick = choose, modifier = Modifier.fillMaxWidth().testTag(CHOOSE_PHOTO_TAG)) {
                Icon(PlatformIcons.photoLibrary(), contentDescription = null)
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(Res.string.sticker_maker_choose_photo))
            }
        }
    }
}

@Composable
internal fun StickerMakerProgress(step: PreparingStep) {
    val download = step as? PreparingStep.DownloadingModel
    StickerMakerMessage(
        title = progressLabel(step),
        body = download?.let { stringResource(Res.string.sticker_maker_downloading_detail) },
        top = {
            ContentSwap(
                targetState = download?.fraction,
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
                contentKey = { it != null },
            ) { fraction ->
                if (fraction != null) {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    CircularProgressIndicator()
                }
            }
        },
    )
}

@Composable
internal fun StickerSavedContent(
    state: StickerMakerState.Saved,
    actions: StickerMakerActions,
) {
    StickerMakerMessage(
        title = stringResource(Res.string.sticker_maker_saved_title),
        body = null,
        top = {
            StickerPreview(
                bitmap = state.bitmap,
                outline = state.outline,
                style = state.style,
                modifier = Modifier.sizeIn(maxWidth = SAVED_PREVIEW_SIZE, maxHeight = SAVED_PREVIEW_SIZE),
            )
        },
    ) {
        Button(onClick = actions.onDone, modifier = Modifier.fillMaxWidth().testTag(DONE_TAG)) {
            Text(stringResource(Res.string.sticker_maker_done))
        }
        Presence(value = actions.onShare) { share ->
            OutlinedButton(onClick = { share(state.stickerId) }, modifier = Modifier.fillMaxWidth().testTag(SHARE_TAG)) {
                Text(stringResource(Res.string.sticker_maker_share))
            }
        }
        Presence(value = actions.onPrint) { print ->
            OutlinedButton(onClick = { print(state.stickerId) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.sticker_maker_print))
            }
        }
        Presence(visible = actions.onChoosePhoto != null) {
            OutlinedButton(onClick = actions.onStartOver, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.sticker_maker_make_another))
            }
        }
    }
}

@Composable
internal fun StickerFailedContent(
    state: StickerMakerState.Failed,
    actions: StickerMakerActions,
) {
    StickerMakerMessage(
        title = state.error.title(),
        body = state.error.body(),
        top = {
            Icon(
                PlatformIcons.error(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(ERROR_ICON_SIZE),
            )
        },
    ) {
        Presence(visible = state.canRetry) {
            Button(onClick = actions.onRetry, modifier = Modifier.fillMaxWidth().testTag(RETRY_TAG)) {
                Text(stringResource(Res.string.sticker_maker_try_again))
            }
        }
        Presence(visible = actions.onChoosePhoto != null) {
            OutlinedButton(onClick = actions.onStartOver, modifier = Modifier.fillMaxWidth().testTag(START_OVER_TAG)) {
                Text(stringResource(Res.string.sticker_maker_start_over))
            }
        }
    }
}

private val MESSAGE_MAX_WIDTH = 480.dp
private val SAVED_PREVIEW_SIZE = 220.dp
private val ERROR_ICON_SIZE = 40.dp
