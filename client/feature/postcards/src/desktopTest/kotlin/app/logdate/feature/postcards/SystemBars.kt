@file:OptIn(InternalComposeUiApi::class)

package app.logdate.feature.postcards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What the system draws over a window: a status bar, a gesture bar and the camera. */
internal data class SystemBars(
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
    val left: Dp = 0.dp,
    val right: Dp = 0.dp,
    val keyboard: Dp = 0.dp,
) {
    companion object {
        /** The bars of the device a window of this size is on. */
        fun on(
            width: Int,
            height: Int,
        ): SystemBars =
            when {
                height < SHORT -> SystemBars(top = 24.dp, bottom = 24.dp, left = 48.dp)
                width < SHORT -> SystemBars(top = 48.dp, bottom = 24.dp)
                else -> SystemBars(top = 32.dp, bottom = 24.dp)
            }

        private const val SHORT = 600
    }
}

/** Tells [content] to stay out of the [bars], and draws them over it the way Android does. */
@Composable
internal fun WithSystemBars(
    bars: SystemBars,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val insets = remember(bars, density) { bars.toInsets(density) }
    CompositionLocalProvider(LocalPlatformWindowInsets provides insets) {
        Box(Modifier.fillMaxSize()) {
            content()
            Drawn(bars)
        }
    }
}

@Composable
private fun Drawn(bars: SystemBars) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            if (bars.bottom > 0.dp) {
                val pill = Size(108.dp.toPx(), 4.dp.toPx())
                val corner = Offset((size.width - pill.width) / 2, size.height - 14.dp.toPx())
                drawRoundRect(ink, corner, pill, CornerRadius(pill.height))
            }
            val camera =
                when {
                    bars.left > 0.dp -> Offset(bars.left.toPx() / 2, size.height / 2)
                    bars.right > 0.dp -> Offset(size.width - bars.right.toPx() / 2, size.height / 2)
                    bars.top > 40.dp -> Offset(size.width / 2, bars.top.toPx() / 2)
                    else -> null
                }
            if (camera != null) drawCircle(Color.Black, 11.dp.toPx(), camera)
        }
        if (bars.top > 0.dp) {
            // Android's own bar grows less with the text size than an app does, so it stays as it is here.
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density)) {
                Text(
                    "9:30",
                    Modifier.align(Alignment.TopStart).padding(start = bars.left + 24.dp).offset(y = (bars.top - 20.dp) / 2),
                    color = ink,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun SystemBars.toInsets(density: Density): PlatformWindowInsets =
    with(density) {
        object : PlatformWindowInsets {
            override val statusBars = PlatformInsets(0, top.roundToPx(), 0, 0)
            override val navigationBars = PlatformInsets(0, 0, 0, bottom.roundToPx())
            override val systemBars = PlatformInsets(0, top.roundToPx(), 0, bottom.roundToPx())
            override val ime = PlatformInsets(0, 0, 0, keyboard.roundToPx())
            override val displayCutout = PlatformInsets(left.roundToPx(), 0, right.roundToPx(), 0)
        }
    }
