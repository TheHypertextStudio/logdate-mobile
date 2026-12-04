@file:Suppress("ktlint:standard:function-naming")

package app.logdate.screenshots.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.logdate.client.domain.dayboundary.HealthConnectGateKind
import app.logdate.client.domain.dayboundary.HealthConnectGateState
import app.logdate.feature.onboarding.ui.CloudAccountSetupContent
import app.logdate.feature.onboarding.ui.MemoriesImportInfoScreen
import app.logdate.feature.onboarding.ui.MemorySelectionScreen
import app.logdate.feature.onboarding.ui.MemorySelectionUiState
import app.logdate.feature.onboarding.ui.OnboardingBirthdayContent
import app.logdate.feature.onboarding.ui.OnboardingCompletionContent
import app.logdate.feature.onboarding.ui.OnboardingDayBoundariesContent
import app.logdate.feature.onboarding.ui.OnboardingLocationContent
import app.logdate.feature.onboarding.ui.OnboardingNotificationsContent
import app.logdate.feature.onboarding.ui.OnboardingOverviewScreen
import app.logdate.feature.onboarding.ui.OnboardingRecommendationsContent
import app.logdate.feature.onboarding.ui.OnboardingStartScreenContent
import app.logdate.feature.onboarding.ui.PersonalIntroContent
import app.logdate.feature.onboarding.ui.PersonalIntroStep
import app.logdate.feature.onboarding.ui.PersonalIntroUiState
import app.logdate.feature.onboarding.ui.WelcomeBackScreenContent
import app.logdate.ui.common.formatting.LocalToday
import kotlinx.datetime.LocalDate

internal val catalogOnboardingMainScenes: List<SharedScreenshotSceneSpec> =
    listOf(
        onboardingScene(SharedScreenshotSceneId.OnboardingStartSplash, standardMatrixVariants) {
            OnTheOpeningsDay {
                OnboardingStartScreenContent(
                    showLanding = false,
                    onGetStarted = {},
                    onSignIn = {},
                    animateContent = false,
                )
            }
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingStartLanding, standardMatrixVariants) {
            OnTheOpeningsDay {
                OnboardingStartScreenContent(
                    showLanding = true,
                    onGetStarted = {},
                    onSignIn = {},
                    animateContent = false,
                )
            }
        },
        onboardingScene(SharedScreenshotSceneId.PersonalIntroName, onboardingStepVariants) {
            PersonalIntroContent(
                uiState =
                    PersonalIntroUiState(
                        name = "Alex",
                        currentStep = PersonalIntroStep.Name,
                    ),
                onNameChanged = {},
                onBioChanged = {},
                onProceedToBio = {},
                onGoBackToName = {},
                onProcessWithLlm = {},
                onBack = {},
                autoFocusInputs = false,
                animateStepTransitions = false,
            )
        },
        onboardingScene(SharedScreenshotSceneId.PersonalIntroBio, onboardingStepVariants) {
            PersonalIntroContent(
                uiState =
                    PersonalIntroUiState(
                        name = "Alex",
                        bio = "I keep a private timeline of the people, places, and moments that matter.",
                        currentStep = PersonalIntroStep.Bio,
                    ),
                onNameChanged = {},
                onBioChanged = {},
                onProceedToBio = {},
                onGoBackToName = {},
                onProcessWithLlm = {},
                onBack = {},
                autoFocusInputs = false,
                animateStepTransitions = false,
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingOverview, onboardingStepVariants) {
            OnboardingOverviewScreen(onBack = {}, onNext = {})
        },
        onboardingScene(SharedScreenshotSceneId.MemoriesImportInfo, onboardingStepVariants) {
            MemoriesImportInfoScreen(onBack = {}, onContinue = {})
        },
        onboardingScene(SharedScreenshotSceneId.MemorySelectionPopulated, standardMatrixVariants) {
            val memories = sampleMemories()
            MemorySelectionScreen(
                uiState =
                    MemorySelectionUiState(
                        allMemories = memories,
                        aiCuratedMemories = memories.take(6),
                        selectedMemoryIds = setOf("sample1", "sample5"),
                        isLoading = false,
                        hasMoreMemories = true,
                    ),
                onBack = {},
                onContinue = {},
                onToggleMemorySelection = {},
                onLoadMoreMemories = {},
                onRefreshMemories = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.CloudAccountSetupCompact, onboardingStepVariants) {
            CloudAccountSetupContent(
                onBack = {},
                onContinue = {},
                onSkip = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingBirthday, onboardingStepVariants) {
            OnboardingBirthdayContent(
                onBack = {},
                onBirthdaySelected = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingRecommendations, onboardingStepVariants) {
            OnboardingRecommendationsContent(
                onBack = {},
                onKeepOn = {},
                onTurnOff = {},
            )
        },
        onboardingScene(
            SharedScreenshotSceneId.OnboardingDayBoundariesConnected,
            onboardingStepVariants,
        ) {
            OnboardingDayBoundariesContent(
                gateState = HealthConnectGateState(HealthConnectGateKind.READY),
                onBack = {},
                onEnable = {},
                onSkip = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingLocation, onboardingStepVariants) {
            OnboardingLocationContent(
                onBack = {},
                onEnable = {},
                onSkip = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingNotifications, onboardingStepVariants) {
            OnboardingNotificationsContent(
                onBack = {},
                onPrimaryAction = {},
                onSkip = {},
                recommendationsEnabled = true,
                hasDecision = false,
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingCompletionCampfire, onboardingStepVariants) {
            OnboardingCompletionCampfireScene()
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingCompletionFinal, standardMatrixVariants) {
            OnboardingCompletionContent(
                shouldShowFinish = true,
                onContinue = {},
                onFinish = {},
            )
        },
        onboardingScene(SharedScreenshotSceneId.OnboardingWelcomeBack, onboardingStepVariants) {
            WelcomeBackScreenContent(name = "Alex")
        },
    )

/**
 * The opening shows today's date on its table. A reference recorded on one day has to match on
 * every other, so these scenes are given a day of their own instead of the day they are run on.
 */
@Composable
private fun OnTheOpeningsDay(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalToday provides LocalDate(2026, 5, 5), content = content)
}
