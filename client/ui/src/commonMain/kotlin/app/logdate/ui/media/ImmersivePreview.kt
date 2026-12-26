package app.logdate.ui.media

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.ImmersiveSystemBarEffect
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import kotlinx.coroutines.launch
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_close
import logdate.client.ui.generated.resources.common_preview
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Shows one finished thing, such as a carousel or a printed postcard, on a dark ground that fills the window.
 *
 * The system bars, the close button and [overlay] leave a few seconds after the last touch, and a tap brings
 * them back. They stay while a screen reader is on. The close button, Back, Escape and, with
 * [swipeDownToLeave], a swipe down all call [onClose].
 *
 * Place it so it fills the window. A caller that has to stay clear of a fold lays out [content] and [overlay]
 * for that itself, because some things are meant to lie across it.
 *
 * @param ground what lies behind the thing. A caller that fades its own ground in passes a transparent one.
 * @param pulled how far a swipe has pulled [content] down, for a caller that carries on from there once it closes
 * @param onKey handles keys other than Escape and returns whether it used them
 * @param overlay what shows and hides with the close button, such as which slide this is. It has the whole window,
 * so it keeps clear of the system bars itself.
 * @param content the thing itself. Its touches reach it first. It can call [AutoHidingControls.keepVisible]
 * while it is being handled.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun ImmersivePreview(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    swipeDownToLeave: Boolean = true,
    ground: Color = MaterialTheme.colorScheme.scrim,
    pulled: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) },
    onKey: (KeyEvent) -> Boolean = { false },
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.(AutoHidingControls) -> Unit,
) {
    val controls = rememberAutoHidingControls(isPlaying = true)
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val leaveAfter = with(LocalDensity.current) { LeaveDistance.toPx() }
    val leaveSpeed = with(LocalDensity.current) { LeaveSpeed.toPx() }
    val root = remember { FocusRequester() }
    val title = stringResource(Res.string.common_preview)

    PlatformBackHandler(enabled = true, onBack = onClose)
    ImmersiveSystemBarEffect(barsVisible = controls.visible)
    // The close button takes the focus with it when it leaves, and keys would stop working.
    LaunchedEffect(controls.visible) { root.requestFocus() }

    Box(
        modifier
            .fillMaxSize()
            .background(ground)
            .semantics { paneTitle = title }
            .onKeyEvent { event ->
                when {
                    event.type != KeyEventType.KeyDown -> {
                        false
                    }

                    event.key == Key.Escape -> {
                        onClose()
                        true
                    }

                    else -> {
                        onKey(event)
                    }
                }
            }.focusRequester(root)
            .focusable()
            .draggable(
                state = rememberDraggableState { by -> scope.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) } },
                orientation = Orientation.Vertical,
                enabled = swipeDownToLeave,
                onDragStopped = { speed ->
                    if (pulled.value > leaveAfter || speed > leaveSpeed) onClose() else pulled.animateTo(0f, settle)
                },
            ).togglesControls(controls),
    ) {
        Box(Modifier.fillMaxSize().offset { IntOffset(0, pulled.value.roundToInt()) }) { content(controls) }
        Presence(visible = controls.visible, modifier = Modifier.fillMaxSize(), axis = PresenceAxis.Fade) {
            Box(Modifier.fillMaxSize()) {
                overlay()
                IconButton(
                    onClick = onClose,
                    colors =
                        IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.mediaScrim,
                            contentColor = MaterialTheme.colorScheme.onMediaScrim,
                        ),
                    modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(Spacing.sm),
                ) {
                    Icon(Icons.Filled.Close, stringResource(Res.string.common_close))
                }
            }
        }
    }
}

/** How far down, or how fast per second, a swipe has to go to leave. */
private val LeaveDistance = 120.dp
private val LeaveSpeed = 800.dp
