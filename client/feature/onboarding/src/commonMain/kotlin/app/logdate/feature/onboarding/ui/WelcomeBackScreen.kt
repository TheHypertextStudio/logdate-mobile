@file:Suppress(
    "ktlint:standard:function-naming",
)
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.onboarding.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.logdate.feature.onboarding.flow.OnboardingFinishResult
import app.logdate.feature.onboarding.flow.OnboardingStep
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.step.StepHero
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepScaffoldDefaults
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.delay
import logdate.client.feature.onboarding.generated.resources.Res
import logdate.client.feature.onboarding.generated.resources.onboarding_welcome_back_description
import logdate.client.feature.onboarding.generated.resources.onboarding_welcome_back_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

const val WELCOME_BACK_ROOT_TAG = "onboarding_welcome_back_root"
private const val WELCOME_BACK_HOLD_MILLIS = 1_200L
private const val WELCOME_BACK_FADE_MILLIS = 360

/**
 * A screen shown to returning users after app setup.
 *
 * Content fades in on entry, holds briefly, then fades out before completing — avoiding the
 * jarring instant snap when the user leaves onboarding.
 */
@Composable
fun WelcomeBackScreen(
    onFinish: () -> Unit,
    onRequirementsIncomplete: (OnboardingStep) -> Unit = {},
    viewModel: WelcomeBackViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
) {
    // I can't believe we have to use a view model for this
    val name by viewModel.nameState.collectAsState()
    var contentVisible by remember { mutableStateOf(false) }
    var finishAttempt by remember { mutableIntStateOf(0) }
    var saveFailed by remember { mutableStateOf(false) }

    LaunchedEffect(finishAttempt) {
        if (finishAttempt == 0) {
            contentVisible = true
            delay(WELCOME_BACK_HOLD_MILLIS)
            contentVisible = false
            delay(WELCOME_BACK_FADE_MILLIS.toLong())
        }
        when (val result = viewModel.finishOnboarding()) {
            OnboardingFinishResult.Finished -> onFinish()
            is OnboardingFinishResult.IncompleteStep -> onRequirementsIncomplete(result.step)
            is OnboardingFinishResult.SaveFailed -> saveFailed = true
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().testTag(WELCOME_BACK_ROOT_TAG),
        color = MaterialTheme.colorScheme.background,
    ) {
        ContentSwap(targetState = saveFailed) { failed ->
            if (failed) {
                OnboardingSaveFailedContent(
                    onRetry = {
                        saveFailed = false
                        finishAttempt++
                    },
                )
            } else {
                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(animationSpec = tween(durationMillis = WELCOME_BACK_FADE_MILLIS)),
                    exit = fadeOut(animationSpec = tween(durationMillis = WELCOME_BACK_FADE_MILLIS)),
                ) {
                    WelcomeBackScreenContent(name = name, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun WelcomeBackScreenContent(
    name: String,
    modifier: Modifier = Modifier,
) {
    FoldableTabletopLayout(
        modifier = modifier,
        minPaneHeight = 220.dp,
        topPane = {
            // One short greeting: splitting it across the hinge would leave a gap in the middle of it.
            WelcomeBackGroup(name = name, modifier = Modifier.fillMaxSize())
        },
        bottomPane = {},
        standardContent = {
            FoldableBookLayout(
                modifier = Modifier.fillMaxSize(),
                minPaneWidth = 320.dp,
                startPane = {
                    WelcomeBackTitlePane(name = name, modifier = Modifier.fillMaxSize())
                },
                endPane = {
                    WelcomeBackBodyPane(modifier = Modifier.fillMaxSize())
                },
                standardContent = {
                    WelcomeBackGroup(name = name, modifier = Modifier.fillMaxSize())
                },
            )
        },
    )
}

@Composable
private fun WelcomeBackGroup(
    name: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomeBackMonogram(name = name)
        Spacer(modifier = Modifier.height(Spacing.xl))
        WelcomeBackTitle(name = name)
        Spacer(modifier = Modifier.height(Spacing.md))
        WelcomeBackBody()
    }
}

@Composable
private fun WelcomeBackTitlePane(
    name: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WelcomeBackMonogram(name = name)
        Spacer(modifier = Modifier.height(Spacing.xl))
        WelcomeBackTitle(name = name)
    }
}

@Composable
private fun WelcomeBackBodyPane(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.padding(Spacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        WelcomeBackBody()
    }
}

@Composable
private fun WelcomeBackMonogram(name: String) {
    StepHero(mark = StepMark(MaterialShapes.Clover8Leaf)) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "",
            style = MaterialTheme.typography.displaySmall,
        )
    }
}

@Composable
private fun WelcomeBackTitle(name: String) {
    Text(
        text = stringResource(Res.string.onboarding_welcome_back_title, name),
        modifier = Modifier.widthIn(max = StepScaffoldDefaults.ContentMaxWidth),
        style = MaterialTheme.typography.headlineLarge.copy(lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun WelcomeBackBody() {
    Text(
        text = stringResource(Res.string.onboarding_welcome_back_description),
        modifier = Modifier.widthIn(max = StepScaffoldDefaults.ContentMaxWidth),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Preview
@Composable
private fun WelcomeBackScreenPreview() {
    LogDateTheme {
        WelcomeBackScreenContent(name = "Willie")
    }
}
