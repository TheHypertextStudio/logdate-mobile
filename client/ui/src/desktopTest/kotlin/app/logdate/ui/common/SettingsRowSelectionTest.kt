package app.logdate.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SettingsRowSelectionTest {
    @Test
    fun selectedRowFillsWithSecondaryContainerAndRoundsItsCorners() =
        runDesktopComposeUiTest {
            var selectedColor = Color.Unspecified
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    selectedColor = MaterialTheme.colorScheme.secondaryContainer
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.width(320.dp).background(Color.Magenta).testTag("row")) {
                            SettingsNavigationItem(
                                title = "Privacy & Security",
                                description = "Data protection and access controls",
                                onClick = {},
                                selected = true,
                            )
                        }
                    }
                }
            }
            mainClock.advanceTimeBy(2_000)
            val pixels = onNodeWithTag("row").captureToImage().toPixelMap()
            val center = pixels[pixels.width / 2, pixels.height / 2]
            assertTrue(center.isClose(selectedColor), "the selected row is filled with secondaryContainer, not $center")
            val corner = pixels[1, 1]
            assertFalse(
                corner.isClose(selectedColor),
                "the selected row's corner is rounded, so the backdrop shows through",
            )
        }

    @Test
    fun ordinaryRowKeepsSquareCorners() =
        runDesktopComposeUiTest {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.width(320.dp).background(Color.Magenta).testTag("row")) {
                            SettingsNavigationItem(
                                title = "Privacy & Security",
                                description = "Data protection",
                                onClick = {},
                            )
                        }
                    }
                }
            }
            val corner = onNodeWithTag("row").captureToImage().toPixelMap()[1, 1]
            assertFalse(corner.isClose(Color.Magenta), "an ordinary row covers its corners")
        }

    private fun Color.isClose(other: Color): Boolean =
        abs(red - other.red) < 0.02f && abs(green - other.green) < 0.02f && abs(blue - other.blue) < 0.02f
}
