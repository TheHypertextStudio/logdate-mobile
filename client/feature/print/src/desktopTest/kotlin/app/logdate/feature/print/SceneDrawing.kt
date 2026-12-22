package app.logdate.feature.print

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import org.jetbrains.skia.Image
import java.io.File

internal const val SCENE_SCALE = 2

/** Draws a screen into `build/reports/print`, after [prepare] and then [act] have changed it. */
@OptIn(ExperimentalTestApi::class)
internal fun DesktopComposeUiTest.draw(
    name: String,
    posture: FoldablePosture?,
    width: Int,
    height: Int,
    isDark: Boolean,
    fontScale: Float,
    direction: LayoutDirection = LayoutDirection.Ltr,
    act: ComposeUiTest.() -> Unit = {},
    prepare: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(SCENE_SCALE.toFloat(), fontScale),
            LocalLayoutDirection provides direction,
        ) {
            provideFoldableLayoutInfo(foldInfo(posture, width, height)) {
                LogDateTheme(dynamicColor = false, darkTheme = isDark, content = content)
            }
        }
    }
    settle()
    prepare()
    settle()
    act()
    settle()
    save(name)
}

@OptIn(ExperimentalTestApi::class)
private fun DesktopComposeUiTest.save(name: String) {
    val output = File("build/reports/print/$name.png")
    output.parentFile.mkdirs()
    output.writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
}

/** Pictures load on other threads, which the test clock doesn't wait for. */
@OptIn(ExperimentalTestApi::class)
private fun DesktopComposeUiTest.settle() {
    waitForIdle()
    Thread.sleep(500)
    waitForIdle()
}

private fun foldInfo(
    posture: FoldablePosture?,
    width: Int,
    height: Int,
): FoldableLayoutInfo {
    if (posture == null) return FoldableLayoutInfo()
    val isBook = posture == FoldablePosture.Book
    val bounds =
        if (isBook) {
            FoldableHingeBounds((width / 2).dp, 0.dp, (width / 2).dp, height.dp, 0.dp, height.dp)
        } else {
            FoldableHingeBounds(0.dp, (height / 2).dp, width.dp, (height / 2).dp, width.dp, 0.dp)
        }
    return FoldableLayoutInfo(
        isFoldable = true,
        posture = posture,
        hinge =
            FoldableHingeInfo(
                orientation = if (isBook) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                state = FoldableHingeState.HalfOpened,
                occlusionType = FoldableOcclusionType.None,
                bounds = bounds,
                isSeparating = true,
            ),
    )
}
