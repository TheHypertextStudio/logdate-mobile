@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.onboarding.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.feature.onboarding.ui.opening.OpeningScene
import app.logdate.ui.creation.EntryCreationShape
import app.logdate.ui.creation.entryCreationBounds
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.rememberDeviceParallaxLayers
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.step.StepWordsScale
import app.logdate.ui.theme.FirstLaunchTheme
import app.logdate.ui.theme.Spacing
import logdate.client.feature.onboarding.generated.resources.Res
import logdate.client.feature.onboarding.generated.resources.onboarding_action_sign_in
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_back
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_continue
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_description
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_overview_action
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_overview_description
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_overview_title
import logdate.client.feature.onboarding.generated.resources.onboarding_opening_title
import org.jetbrains.compose.resources.stringResource

/**
 * The first screen of the app, and the timeline it turns into.
 *
 * Both are one step, laid out by [StepScaffold] like every other onboarding step, which is what
 * keeps the title and the actions where the next step has them. What makes it the opening is the
 * scene around them: [OpeningScene] fills the whole screen with the things LogDate keeps, and the
 * same pieces stay on the table when [overview] lines them up by day, so nothing is swapped out
 * between the two.
 */
@Composable
internal fun OnboardingOpeningScreen(
    overview: Boolean,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    showControls: Boolean = true,
    animateScene: Boolean = true,
    backProgress: () -> Float? = { null },
) {
    FirstLaunchTheme {
        val colors = MaterialTheme.colorScheme
        val parallax = rememberDeviceParallaxLayers(enabled = animateScene)
        val tidy = rememberTidyProgress(overview, animateScene, backProgress)
        BoxWithConstraints(
            modifier =
                modifier
                    .fillMaxSize()
                    .testTag(ONBOARDING_START_ROOT_TAG)
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.tertiaryContainer.copy(alpha = 0.32f), colors.surface, colors.surface),
                        ),
                    ),
        ) {
            StepScaffold(
                title =
                    stringResource(
                        if (overview) Res.string.onboarding_opening_overview_title else Res.string.onboarding_opening_title,
                    ),
                // A short phone keeps the standard type, so the table still reaches the sides around the words.
                words =
                    if (maxHeight >=
                        PROMINENT_WORDS_MIN_HEIGHT
                    ) {
                        StepWordsScale.Prominent
                    } else {
                        StepWordsScale.Standard
                    },
                supportingText =
                    stringResource(
                        if (overview) Res.string.onboarding_opening_overview_description else Res.string.onboarding_opening_description,
                    ),
                onBack = null,
                containerColor = Color.Transparent,
                scene = { bounds ->
                    OpeningScene(
                        bounds,
                        tidied = overview,
                        tidy = { tidy.value },
                        animate = animateScene,
                        parallax = parallax::at,
                    )
                },
                actions = {
                    Presence(visible = showControls) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            OpeningActions(overview, onContinue, onBack, onSignIn)
                        }
                    }
                },
            )
        }
    }
}

/**
 * How tidied the table is, from loose (0) to today's pile lined up on its page (1). It springs to
 * [overview], and while a predictive back gesture is in progress it follows the finger instead,
 * then springs on from wherever the gesture left it.
 */
@Composable
private fun rememberTidyProgress(
    overview: Boolean,
    animate: Boolean,
    backProgress: () -> Float?,
): Animatable<Float, AnimationVector1D> {
    val tidy = remember { Animatable(if (overview) 1f else 0f) }
    val reducedMotion by rememberSystemReduceMotion()
    val moving = animate && !reducedMotion
    val scrubbing by remember { derivedStateOf { backProgress() != null } }
    LaunchedEffect(overview, moving, scrubbing) {
        if (scrubbing) {
            snapshotFlow { backProgress() }.collect { progress ->
                if (progress != null) tidy.snapTo(1f - progress * BACK_GESTURE_REACH)
            }
            return@LaunchedEffect
        }
        val target = if (overview) 1f else 0f
        if (moving) tidy.animateTo(target, spring(dampingRatio = 0.7f, stiffness = 115f)) else tidy.snapTo(target)
    }
    return tidy
}

// A full back gesture takes the page this far apart before it is let go.
private const val BACK_GESTURE_REACH = 0.8f

@Composable
private fun OpeningActions(
    overview: Boolean,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
) {
    StepPrimaryButton(
        text =
            stringResource(
                if (overview) Res.string.onboarding_opening_continue else Res.string.onboarding_opening_overview_action,
            ),
        onClick = onContinue,
        // "Add your first memory" grows into the first entry, as the create button does from Home.
        modifier =
            Modifier
                .entryCreationBounds(
                    if (overview) FIRST_ENTRY_CREATION_SOURCE else null,
                    sourceShape = EntryCreationShape.Round,
                ).testTag(if (overview) ONBOARDING_OVERVIEW_CONTINUE_TAG else ONBOARDING_START_GET_STARTED_TAG),
    )
    StepSecondaryButton(
        text =
            stringResource(
                if (overview) Res.string.onboarding_opening_back else Res.string.onboarding_action_sign_in,
            ),
        onClick = if (overview) onBack else onSignIn,
        modifier = Modifier.testTag(if (overview) "onboarding_overview_back" else ONBOARDING_START_FROM_BACKUP_TAG),
    )
}

/** The create button the first entry grows out of: "Add your first memory" on the overview. */
const val FIRST_ENTRY_CREATION_SOURCE = "onboarding-first-entry"

// The opening sets its words a size larger on screens at least this tall.
private val PROMINENT_WORDS_MIN_HEIGHT = 720.dp
