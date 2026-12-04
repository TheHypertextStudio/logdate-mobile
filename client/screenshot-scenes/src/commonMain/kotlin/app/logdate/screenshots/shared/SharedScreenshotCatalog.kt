@file:Suppress("ktlint:standard:function-naming")

package app.logdate.screenshots.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.theme.FirstLaunchTheme

object SharedScreenshotCatalog {
    val onboardingMainScenes: List<SharedScreenshotSceneSpec> = catalogOnboardingMainScenes
    val onboardingExtendedScenes: List<SharedScreenshotSceneSpec> = catalogOnboardingExtendedScenes
    val settingsScenes: List<SharedScreenshotSceneSpec> =
        personalSettingsScenes + quietSaveScenes + systemSettingsScenes + nativeBackupScenes + journalStorageScenes +
            settingsRowScenes + connectedAssistantScenes + androidAssistantScenes
    val editorScenes: List<SharedScreenshotSceneSpec> = entryPageScenes
    val searchScenes: List<SharedScreenshotSceneSpec> = catalogSearchScenes
    val desktopOnlyScenes: List<SharedScreenshotSceneSpec> = catalogDesktopOnlyScenes
    val allScenes: List<SharedScreenshotSceneSpec> =
        onboardingMainScenes +
            onboardingExtendedScenes +
            editorScenes +
            settingsScenes +
            watchSettingsScenes +
            searchScenes +
            desktopOnlyScenes +
            provenanceScenes

    fun scene(id: SharedScreenshotSceneId): SharedScreenshotSceneSpec = allScenes.first { it.id == id }
}

@Composable
@Suppress("ktlint:standard:function-naming")
fun SharedScreenshotScene(sceneId: SharedScreenshotSceneId) {
    SharedScreenshotCatalog.scene(sceneId).content()
}

fun screenshotBaselineName(
    scene: SharedScreenshotSceneSpec,
    variant: ScreenshotSceneVariant,
): String =
    variant.viewport.baselineSuffix.takeIf { it.isNotBlank() }?.let { suffix ->
        "${scene.id.value}--$suffix"
    } ?: scene.id.value

internal fun sharedScene(
    id: SharedScreenshotSceneId,
    group: ScreenshotSceneGroup,
    variants: List<ScreenshotSceneVariant>,
    content: @Composable () -> Unit,
): SharedScreenshotSceneSpec =
    SharedScreenshotSceneSpec(
        id = id,
        group = group,
        variants = variants,
        content = content,
    )

/**
 * A scene of the first-launch flow, drawn the way the onboarding route draws every one of its
 * steps: inside [FirstLaunchTheme], on that theme's background.
 */
internal fun onboardingScene(
    id: SharedScreenshotSceneId,
    variants: List<ScreenshotSceneVariant>,
    content: @Composable () -> Unit,
): SharedScreenshotSceneSpec =
    sharedScene(id, ScreenshotSceneGroup.ONBOARDING, variants) {
        FirstLaunchTheme {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                content()
            }
        }
    }
