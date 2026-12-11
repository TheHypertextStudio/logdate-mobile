package app.logdate.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import app.logdate.feature.core.main.HomeRoute
import app.logdate.ui.navigation.routeClass
import kotlin.reflect.KClass

private typealias SceneTransition = AnimatedContentTransitionScope<Scene<*>>.() -> ContentTransform
private typealias PredictiveSceneTransition = AnimatedContentTransitionScope<Scene<*>>.(Int) -> ContentTransform

private fun sceneRouteClass(scene: Scene<*>?): KClass<out NavKey>? = scene?.entries?.lastOrNull()?.routeClass()

private val transitionEasing = FastOutSlowInEasing
private const val ROUTE_SLIDE_MILLIS = 380

private fun forwardSlideFade(): ContentTransform =
    (
        slideInHorizontally(tween(ROUTE_SLIDE_MILLIS, easing = transitionEasing)) { it } +
            fadeIn(tween(300, easing = transitionEasing))
    ) togetherWith (
        slideOutHorizontally(tween(ROUTE_SLIDE_MILLIS, easing = transitionEasing)) { -it / 3 } +
            fadeOut(tween(240, easing = transitionEasing))
    )

private fun popSlideFade(): ContentTransform =
    (
        slideInHorizontally(tween(ROUTE_SLIDE_MILLIS, easing = transitionEasing)) { -it / 3 } +
            fadeIn(tween(300, easing = transitionEasing))
    ) togetherWith (
        slideOutHorizontally(tween(ROUTE_SLIDE_MILLIS, easing = transitionEasing)) { it } +
            fadeOut(tween(240, easing = transitionEasing))
    )

private val editorRouteTransitions =
    RouteTransitions(
        forward = {
            if (sceneRouteClass(initialState) == HomeRoute::class) {
                EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
            } else {
                forwardSlideFade()
            }
        },
        pop = {
            if (sceneRouteClass(targetState) == HomeRoute::class) {
                EnterTransition.None togetherWith fadeOut()
            } else {
                popSlideFade()
            }
        },
        predictivePop = { _ ->
            if (sceneRouteClass(targetState) == HomeRoute::class) {
                EnterTransition.None togetherWith fadeOut()
            } else {
                popSlideFade()
            }
        },
    )

internal val editorRouteTransitionMetadata: Map<String, Any> =
    editorRouteTransitions.toMetadata()

/**
 * Onboarding steps pass with a shared-axis fade-through: the step that leaves is gone before the
 * next one appears, so two steps are never drawn over each other. Both shift a little along the
 * direction of travel. Predictive back runs the same transition backwards with the gesture.
 */
private fun onboardingAxis(forward: Boolean): ContentTransform {
    val direction = if (forward) 1 else -1
    return (
        slideInHorizontally(tween(AXIS_MILLIS, easing = transitionEasing)) { (it * AXIS_SHIFT).toInt() * direction } +
            fadeIn(tween(AXIS_MILLIS - AXIS_OUT_MILLIS, delayMillis = AXIS_OUT_MILLIS, easing = LinearOutSlowInEasing))
    ) togetherWith (
        slideOutHorizontally(tween(AXIS_MILLIS, easing = transitionEasing)) { -(it * AXIS_SHIFT).toInt() * direction } +
            fadeOut(tween(AXIS_OUT_MILLIS, easing = FastOutLinearInEasing))
    )
}

// Material's shared-axis timing: the old step fades out over the first 90 ms of 300, then the new one fades in.
private const val AXIS_MILLIS = 300
private const val AXIS_OUT_MILLIS = 90

// How far the steps shift, as a share of the screen's width.
private const val AXIS_SHIFT = 0.08f

internal val onboardingRouteTransitionMetadata: Map<String, Any> =
    RouteTransitions(
        forward = { onboardingAxis(forward = true) },
        pop = { onboardingAxis(forward = false) },
        predictivePop = { _ -> onboardingAxis(forward = false) },
    ).toMetadata()

/**
 * The first entry grows out of the opening's button as a container transform, so the routes
 * themselves don't move: the opening stays put until the transform ends, and on the way back the
 * entry fades while it shrinks into the button.
 */
internal val firstEntryRouteTransitionMetadata: Map<String, Any> =
    RouteTransitions(
        forward = { EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished },
        pop = { EnterTransition.None togetherWith fadeOut() },
        predictivePop = { _ -> EnterTransition.None togetherWith fadeOut() },
    ).toMetadata()

internal val homeRouteTransitionMetadata: Map<String, Any> =
    RouteTransitions(
        forward = {
            fadeIn(tween(420, easing = transitionEasing)) togetherWith
                fadeOut(tween(280, easing = transitionEasing))
        },
        pop = {
            fadeIn(tween(320, easing = transitionEasing)) togetherWith
                fadeOut(tween(240, easing = transitionEasing))
        },
        predictivePop = { _ ->
            fadeIn(tween(320, easing = transitionEasing)) togetherWith
                fadeOut(tween(240, easing = transitionEasing))
        },
    ).toMetadata()

private data class RouteTransitions(
    val forward: SceneTransition,
    val pop: SceneTransition,
    val predictivePop: PredictiveSceneTransition,
) {
    fun toMetadata(): Map<String, Any> =
        NavDisplay.transitionSpec(forward) +
            NavDisplay.popTransitionSpec(pop) +
            NavDisplay.predictivePopTransitionSpec(predictivePop)
}
