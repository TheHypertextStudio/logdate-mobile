package app.logdate.feature.editor.ui.scenes

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.datastore.EntryStartMode
import app.logdate.feature.editor.ui.EntryEditorContent
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.VideoBlockUiState
import app.logdate.feature.editor.ui.handwriting.samplePhotoUri
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.jetbrains.skia.Image
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/** Renders the production editor in the states a first entry passes through, for review sheets. */
@OptIn(ExperimentalTestApi::class)
@RunWith(Parameterized::class)
class FirstEntryScenesTest(
    private val name: String,
    private val width: Int,
    private val height: Int,
) {
    @Test
    fun capture() =
        runDesktopComposeUiTest(width = width, height = height) {
            val scope = MainScope()
            val vm = productionEditorViewModel(scope)
            setContent {
                LogDateTheme(darkTheme = name.contains("dark"), dynamicColor = false) {
                    EntryEditorContent(
                        onNavigateBack = {},
                        onEntrySaved = {},
                        viewModel = vm,
                        handwritingEnabled = true,
                    )
                }
            }
            waitForIdle()
            when {
                name.contains("opened") -> {
                    vm.initializePreferredEntryMode(EntryStartMode.TEXT)
                }

                name.contains("video") -> {
                    val video = vm.createNewBlock(BlockType.VIDEO) as VideoBlockUiState
                    vm
                        .updateBlock(
                            video.copy(uri = samplePhotoUri(), durationMs = 14_000, presentation = scenePresentation()),
                        )
                    waitForIdle()
                    vm.updateBlock(
                        (
                            vm.editorState.value.blocks
                                .first { it.id == video.id } as VideoBlockUiState
                        ).copy(caption = sceneCaption()),
                    )
                    vm.setExpandedBlockId(video.id)
                }

                name.contains("gallery") -> {
                    val image = vm.createNewBlock(BlockType.IMAGE) as ImageBlockUiState
                    vm
                        .updateBlock(
                            image
                                .copy(
                                    uri = samplePhotoUri(),
                                    caption = sceneCaption(),
                                    presentation = scenePresentation(),
                                ),
                        )
                    vm.setExpandedBlockId(image.id)
                }

                name.contains("photo") -> {
                    val camera = vm.createNewBlock(BlockType.CAMERA) as CameraBlockUiState
                    vm.updateBlock(camera.copy(uri = samplePhotoUri(), presentation = scenePresentation()))
                    waitForIdle()
                    vm.updateBlock(
                        (
                            vm.editorState.value.blocks
                                .first { it.id == camera.id } as CameraBlockUiState
                        ).copy(caption = sceneCaption()),
                    )
                    vm.setExpandedBlockId(camera.id)
                }
            }
            waitForIdle()
            Thread.sleep(1500)
            waitForIdle()
            if (name.contains("back")) {
                onNodeWithContentDescription("Return to entry").performClick()
                waitForIdle()
                Thread.sleep(800)
                waitForIdle()
            }
            File("build/reports/first-entry/$name.png").apply {
                parentFile.mkdirs()
                writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
            }
            scope.cancel()
        }

    private fun scenePresentation() =
        if (name.contains("framed")) PhotoPresentation.Framed else PhotoPresentation.EdgeToEdge

    private fun sceneCaption() =
        when {
            name.contains("video") && (name.contains("captioned") || name.contains("framed")) -> "Jumping off the dock"
            name.contains("captioned") || name.contains("framed") -> "Saturday at the lake"
            else -> ""
        }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> =
            listOf(
                arrayOf("phone-empty", 412, 915),
                arrayOf("phone-opened", 412, 915),
                arrayOf("phone-photo", 412, 915),
                arrayOf("phone-photo-back", 412, 915),
                arrayOf("phone-gallery", 412, 915),
                arrayOf("phone-dark-opened", 412, 915),
                arrayOf("tablet-opened", 1280, 800),
                arrayOf("tablet-photo", 1280, 800),
                arrayOf("phone-photo-captioned", 412, 915),
                arrayOf("phone-photo-framed", 412, 915),
                arrayOf("phone-dark-photo-framed", 412, 915),
                arrayOf("phone-gallery-framed", 412, 915),
                arrayOf("tablet-photo-captioned", 1280, 800),
                arrayOf("tablet-photo-framed", 1280, 800),
                arrayOf("phone-photo-framed-back", 412, 915),
                arrayOf("phone-photo-captioned-back", 412, 915),
                arrayOf("phone-video-captioned", 412, 915),
                arrayOf("phone-video-framed", 412, 915),
                arrayOf("phone-video-captioned-back", 412, 915),
                arrayOf("phone-video-framed-back", 412, 915),
                arrayOf("small-phone-photo-captioned-back", 360, 800),
            )
    }
}
