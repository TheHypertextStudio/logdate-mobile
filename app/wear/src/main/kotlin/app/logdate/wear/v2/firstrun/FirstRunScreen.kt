package app.logdate.wear.v2.firstrun

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.wear.R
import app.logdate.wear.v2.theme.WearShapes
import app.logdate.wear.v2.ui.LoadingMark
import app.logdate.wear.v2.ui.MarkTone
import app.logdate.wear.v2.ui.ShapeMark

object FirstRunTags {
    const val SCREEN = "first_run_screen"
    const val TITLE = "first_run_title"
    const val PICTURE = "first_run_picture"
    const val BODY = "first_run_body"
    const val PRIMARY = "first_run_primary"
    const val SECONDARY = "first_run_secondary"
}

/** What the first run does when the person acts. */
data class FirstRunActions(
    val onStart: () -> Unit,
    val onRetry: () -> Unit,
    val onGetApp: () -> Unit,
    val onFinish: () -> Unit,
)

/**
 * One first-run step on a fixed frame: the title, the picture and the primary action fill the first
 * screen on every watch size, and the explanation and Not now follow below it. Only the picture,
 * the copy and the primary label change from step to step.
 */
@Composable
fun FirstRunScreen(
    state: FirstRunState,
    actions: FirstRunActions,
    timeText: @Composable () -> Unit = { TimeText() },
) {
    val step = state.frame()
    val picture = pictureSize(LocalConfiguration.current.screenHeightDp)
    ScreenScaffold(timeText = timeText) { contentPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag(FirstRunTags.SCREEN),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = PresenceArrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(step.title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().headingText().testTag(FirstRunTags.TITLE),
            )
            Box(
                modifier = Modifier.fillMaxWidth().height(picture.slot),
                contentAlignment = Alignment.Center,
            ) {
                StepMark(state.look(), step.picture, picture)
            }
            Button(
                onClick = { step.onPrimary?.invoke(actions) },
                enabled = step.onPrimary != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag(FirstRunTags.PRIMARY),
            ) {
                Text(stringResource(step.primaryLabel))
            }
            Text(
                text = stringResource(step.body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag(FirstRunTags.BODY),
            )
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                Presence(visible = step.canLeave, axis = PresenceAxis.None) {
                    CompactButton(
                        onClick = actions.onFinish,
                        modifier = Modifier.fillMaxWidth().testTag(FirstRunTags.SECONDARY),
                    ) {
                        Text(stringResource(R.string.wear_first_run_not_now))
                    }
                }
            }
        }
    }
}

/** The picture's slot, its mark and icon. A small watch gets a smaller picture so Start stays on the first screen. */
internal data class PictureSize(
    val slot: Dp,
    val icon: Dp,
) {
    val mark: Dp get() = slot
}

internal fun pictureSize(screenHeightDp: Int): PictureSize =
    if (screenHeightDp < LARGE_WATCH_HEIGHT_DP) PictureSize(slot = 40.dp, icon = 22.dp) else PictureSize(slot = 64.dp, icon = 32.dp)

private const val LARGE_WATCH_HEIGHT_DP = 210

/** The copy, picture and primary action of one step. A null [onPrimary] shows a status that can't be pressed. */
private class FrameCopy(
    @StringRes val title: Int,
    @StringRes val body: Int,
    val picture: ImageVector,
    @StringRes val primaryLabel: Int,
    val onPrimary: ((FirstRunActions) -> Unit)?,
    val canLeave: Boolean,
)

/**
 * How a step's picture looks. Each step has its own [shape] and [tone], so steps are told apart at a
 * glance; a step that waits on the phone ([waiting]) shows a mark that keeps changing shape instead.
 */
private class StepLook(
    val shape: RoundedPolygon,
    val tone: MarkTone,
    val waiting: Boolean = false,
)

private fun FirstRunState.look(): StepLook =
    when (this) {
        FirstRunState.Welcome, FirstRunState.Finished -> StepLook(WearShapes.Cookie9, MarkTone.Primary)
        is FirstRunState.Phone -> step.look()
    }

private fun PhoneStep.look(): StepLook =
    when (this) {
        PhoneStep.Looking -> StepLook(WearShapes.Cookie9, MarkTone.Secondary, waiting = true)
        PhoneStep.Linking -> StepLook(WearShapes.Cookie9, MarkTone.Primary, waiting = true)
        PhoneStep.Installing -> StepLook(WearShapes.Cookie9, MarkTone.Tertiary, waiting = true)
        is PhoneStep.Linked -> StepLook(WearShapes.Burst, MarkTone.Tertiary)
        is PhoneStep.GetApp -> StepLook(WearShapes.Flower, MarkTone.Secondary)
        is PhoneStep.GetAppFailed -> StepLook(WearShapes.Clover, MarkTone.Error)
        PhoneStep.BluetoothOff -> StepLook(WearShapes.Scallop, MarkTone.Quiet)
        PhoneStep.NotFound -> StepLook(WearShapes.Cookie4, MarkTone.Quiet)
        PhoneStep.LinkFailed -> StepLook(WearShapes.Gem, MarkTone.Error)
        PhoneStep.Unsupported -> StepLook(WearShapes.Cookie6, MarkTone.Quiet)
    }

/** The step's picture: its icon in the step's shape, morphing from the last step's shape. */
@Composable
private fun StepMark(
    look: StepLook,
    picture: ImageVector,
    size: PictureSize,
) {
    val icon: @Composable BoxScope.() -> Unit = {
        ContentSwap(targetState = picture, contentAlignment = Alignment.Center) { shown ->
            Icon(imageVector = shown, contentDescription = null, modifier = Modifier.size(size.icon))
        }
    }
    val tag = Modifier.testTag(FirstRunTags.PICTURE)
    ContentSwap(targetState = look.waiting, contentAlignment = Alignment.Center) { waiting ->
        if (waiting) {
            LoadingMark(tone = look.tone, size = size.mark, modifier = tag, content = icon)
        } else {
            ShapeMark(shape = look.shape, tone = look.tone, size = size.mark, modifier = tag, content = icon)
        }
    }
}

private fun FirstRunState.frame(): FrameCopy =
    when (this) {
        FirstRunState.Welcome, FirstRunState.Finished -> welcome()
        is FirstRunState.Phone -> step.frame()
    }

private fun welcome() =
    FrameCopy(
        title = R.string.wear_first_run_welcome_title,
        body = R.string.wear_first_run_welcome_body,
        picture = Icons.Filled.Mic,
        primaryLabel = R.string.wear_first_run_start,
        onPrimary = { it.onStart() },
        canLeave = true,
    )

private fun PhoneStep.frame(): FrameCopy =
    when (this) {
        PhoneStep.Looking -> {
            FrameCopy(
                R.string.wear_first_run_looking_title,
                R.string.wear_first_run_looking_body,
                Icons.Filled.PhoneAndroid,
                R.string.wear_first_run_looking_button,
                null,
                canLeave = true,
            )
        }

        PhoneStep.Linking -> {
            FrameCopy(
                R.string.wear_first_run_linking_title,
                R.string.wear_first_run_linking_body,
                Icons.Filled.Link,
                R.string.wear_first_run_linking_button,
                null,
                canLeave = true,
            )
        }

        is PhoneStep.Linked -> {
            FrameCopy(
                R.string.wear_first_run_linked_title,
                if (this.returning) R.string.wear_first_run_linked_returning_body else R.string.wear_first_run_linked_body,
                Icons.Filled.Check,
                R.string.wear_first_run_done,
                { it.onFinish() },
                canLeave = false,
            )
        }

        is PhoneStep.GetApp -> {
            FrameCopy(
                R.string.wear_first_run_get_app_title,
                R.string.wear_first_run_get_app_body,
                Icons.Filled.Download,
                R.string.wear_first_run_get_app_button,
                { it.onGetApp() },
                canLeave = true,
            )
        }

        PhoneStep.Installing -> {
            FrameCopy(
                R.string.wear_first_run_installing_title,
                R.string.wear_first_run_installing_body,
                Icons.Filled.Download,
                R.string.wear_first_run_installing_button,
                null,
                canLeave = true,
            )
        }

        else -> {
            problemFrame()
        }
    }

/** Steps that say something went wrong or that the person can leave. */
private fun PhoneStep.problemFrame(): FrameCopy =
    when (this) {
        is PhoneStep.GetAppFailed -> {
            FrameCopy(
                R.string.wear_first_run_get_app_failed_title,
                R.string.wear_first_run_get_app_failed_body,
                Icons.Filled.ErrorOutline,
                R.string.wear_first_run_try_again,
                { it.onGetApp() },
                canLeave = true,
            )
        }

        PhoneStep.BluetoothOff -> {
            FrameCopy(
                R.string.wear_first_run_bluetooth_title,
                R.string.wear_first_run_bluetooth_body,
                Icons.Filled.BluetoothDisabled,
                R.string.wear_first_run_bluetooth_button,
                null,
                canLeave = true,
            )
        }

        PhoneStep.NotFound -> {
            FrameCopy(
                R.string.wear_first_run_not_found_title,
                R.string.wear_first_run_not_found_body,
                Icons.Filled.SearchOff,
                R.string.wear_first_run_try_again,
                { it.onRetry() },
                canLeave = true,
            )
        }

        PhoneStep.LinkFailed -> {
            FrameCopy(
                R.string.wear_first_run_link_failed_title,
                R.string.wear_first_run_link_failed_body,
                Icons.Filled.ErrorOutline,
                R.string.wear_first_run_try_again,
                { it.onRetry() },
                canLeave = true,
            )
        }

        PhoneStep.Unsupported -> {
            FrameCopy(
                R.string.wear_first_run_unsupported_title,
                R.string.wear_first_run_unsupported_body,
                Icons.Filled.Info,
                R.string.wear_first_run_continue,
                { it.onFinish() },
                canLeave = false,
            )
        }

        else -> {
            error("No problem copy for $this")
        }
    }
