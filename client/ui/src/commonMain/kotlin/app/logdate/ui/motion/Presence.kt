@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter

/*
 * Presence and content swaps for the whole app.
 *
 * UI never appears, disappears, or swaps through a bare `if`, `when`, or `?.let`: those change on a single
 * frame. `checkComposeVisibilityContract` enforces this. Use:
 *
 * - [Presence] with a Boolean for something that shows and hides.
 * - [Presence] with a nullable value for something that shows while a value exists. The last value stays on
 *   screen while the exit runs, so the content never renders empty or blank on its way out.
 * - [ContentSwap] when one piece of UI replaces another (loading, content, error; empty and filled).
 *
 * Every transition shares one motion language from the theme's expressive motion scheme. Size changes use
 * the critically damped effects springs, never the bouncy spatial springs: a size that overshoots past zero
 * is clamped, which reads as a snap on the last frames of an exit. Entrances scale in on the spatial spring,
 * so they still feel springy. With reduced motion, everything only fades.
 *
 * Something that floats, with a shadow or round corners, comes and goes with `clips = false`: it keeps its full
 * size and shape while the room it takes grows or shrinks, instead of being cut off at a moving edge.
 */

/** How UI arrives and leaves. Read from [presenceTransitions] so every surface shares one motion language. */
class PresenceTransitions internal constructor(
    val enter: EnterTransition,
    val exit: ExitTransition,
)

/**
 * [Vertical] and [Horizontal] grow and shrink the layout; [None] fades and scales in place; [Fade] only fades, at
 * full size from the first frame, for tall content whose layout must be final at once (such as content above a
 * position the page scrolls to).
 */
enum class PresenceAxis { Vertical, Horizontal, None, Fade }

@Composable
fun presenceTransitions(
    axis: PresenceAxis,
    clips: Boolean = true,
): PresenceTransitions {
    val reduceMotion by rememberSystemReduceMotion()
    val motion = MaterialTheme.motionScheme
    val fadeIn = fadeIn(motion.defaultEffectsSpec())
    val fadeOut = fadeOut(motion.fastEffectsSpec())
    if (reduceMotion) return PresenceTransitions(fadeIn, fadeOut)
    val size = motion.defaultEffectsSpec<IntSize>()
    return when (axis) {
        PresenceAxis.Fade -> {
            PresenceTransitions(fadeIn, fadeOut)
        }

        PresenceAxis.Vertical -> {
            PresenceTransitions(
                enter = fadeIn + expandVertically(size, expandFrom = Alignment.Top, clip = clips),
                exit = fadeOut + shrinkVertically(size, shrinkTowards = Alignment.Top, clip = clips),
            )
        }

        PresenceAxis.Horizontal -> {
            PresenceTransitions(
                enter = fadeIn + expandHorizontally(size, expandFrom = Alignment.Start, clip = clips),
                exit = fadeOut + shrinkHorizontally(size, shrinkTowards = Alignment.Start, clip = clips),
            )
        }

        PresenceAxis.None -> {
            PresenceTransitions(
                enter = fadeIn + scaleIn(motion.defaultSpatialSpec(), initialScale = ENTER_SCALE),
                exit = fadeOut + scaleOut(motion.fastEffectsSpec(), targetScale = ENTER_SCALE),
            )
        }
    }
}

/**
 * Shows [content] while [visible]. By default it grows and shrinks vertically, so siblings in a column move
 * smoothly. Use [PresenceAxis.Horizontal] in a row and [PresenceAxis.None] for overlays that should fade and
 * scale in place without pushing anything.
 *
 * These are plain functions, not `ColumnScope`/`RowScope` extensions: a scoped overload fails to resolve inside
 * a `Box` nested in a `Column`, which is how `AnimatedVisibility`'s own overloads trip people up.
 *
 * @param clips whether content is cut off at the edge of the room it has so far while it grows and shrinks. Use false
 * for something that floats over what is around it.
 */
@Composable
fun Presence(
    visible: Boolean,
    modifier: Modifier = Modifier,
    axis: PresenceAxis = PresenceAxis.Vertical,
    clips: Boolean = true,
    label: String = PRESENCE_LABEL,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val transitions = presenceTransitions(axis, clips)
    val state = remember { MutableTransitionState(visible) }
    state.targetState = visible
    // A spaced column gives a thin child that is still growing only part of its gap, and only its next layout
    // can hand over the rest. Saying when an animation ends asks for that layout; nothing else would.
    LaunchedEffect(state) {
        snapshotFlow { state.isIdle }.drop(1).filter { it }.collect { PresenceSettles.settled() }
    }
    // What grows with its room is cut off there anyway, so its fade needs no room for a shadow.
    val isInPlace = axis == PresenceAxis.None || axis == PresenceAxis.Fade
    val room = if (isInPlace || !clips) ShadowSpace else 0.dp
    AnimatedVisibility(
        visibleState = state,
        modifier = modifier.withoutShadowRoom(room),
        enter = transitions.enter,
        exit = transitions.exit,
        label = label,
    ) { ShadowRoom(room) { content() } }
}

/** Shows [content] while [value] is non-null, keeping the last value on screen while it leaves. */
@Composable
fun <T : Any> Presence(
    value: T?,
    modifier: Modifier = Modifier,
    axis: PresenceAxis = PresenceAxis.Vertical,
    clips: Boolean = true,
    label: String = PRESENCE_LABEL,
    content: @Composable AnimatedVisibilityScope.(T) -> Unit,
) {
    val held = rememberHeld(value)
    Presence(visible = value != null, modifier = modifier, axis = axis, clips = clips, label = label) {
        // Only null before the value first arrives, when nothing is visible yet.
        content(held ?: return@Presence)
    }
}

@Composable
private fun <T : Any> rememberHeld(value: T?): T? {
    var held by remember { mutableStateOf(value) }
    if (value != null) held = value
    return held
}

/**
 * Replaces one piece of UI with another. Branch on the lambda's state, never on the outer value: the outgoing
 * content must keep rendering the state it was shown for while it leaves. [contentKey] decides what counts as
 * a different piece of UI (by default the state itself); key by type to keep a loaded screen in place while its
 * data updates.
 */
@Composable
fun <S> ContentSwap(
    targetState: S,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    contentKey: (S) -> Any? = { it },
    label: String = CONTENT_SWAP_LABEL,
    content: @Composable AnimatedContentScope.(S) -> Unit,
) {
    val transform = contentSwapTransform<S>()
    // The box takes the caller's modifier and places the swap by [contentAlignment], as the box around a plain
    // branch did. Given a filling modifier itself, the swap pins its content to the top whatever the alignment.
    Box(modifier, contentAlignment = contentAlignment) {
        AnimatedContent(
            targetState = targetState,
            modifier = Modifier.withoutShadowRoom(ShadowSpace),
            transitionSpec = { transform() },
            contentAlignment = contentAlignment,
            label = label,
            contentKey = contentKey,
        ) { state ->
            ShadowRoom(ShadowSpace) { content(state) }
        }
    }
}

/** The shared swap: the new content fades and settles in on the spatial spring while the old one fades out. */
@Composable
fun <S> contentSwapTransform(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val reduceMotion by rememberSystemReduceMotion()
    val motion = MaterialTheme.motionScheme
    val fadeIn = fadeIn(motion.defaultEffectsSpec())
    val fadeOut = fadeOut(motion.fastEffectsSpec())
    val size = SizeTransform(clip = false) { _, _ -> motion.defaultEffectsSpec() }
    val enter = if (reduceMotion) fadeIn else fadeIn + scaleIn(motion.defaultSpatialSpec(), initialScale = SWAP_SCALE)
    return { (enter togetherWith fadeOut).using(size) }
}

private const val ENTER_SCALE = 0.92f
private const val SWAP_SCALE = 0.96f

/** More than the shadow of anything that floats over the app. */
private val ShadowSpace = 16.dp

/** Animation inspector names; never shown to people. */
private const val PRESENCE_LABEL = "Presence"
private const val CONTENT_SWAP_LABEL = "ContentSwap"
