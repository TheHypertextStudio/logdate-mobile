package app.logdate.feature.library.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryPhotoSize
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Photos keep their shapes, and pinching, a mouse, a keyboard and a screen reader all change their size. */
@OptIn(ExperimentalTestApi::class)
class MediaThumbnailGridSizeTest {
    private val shapes = listOf(0.75f, 1.33f, 1f, 1.78f)

    // One a day, newest first, so each has its own description.
    private val items =
        List(28) { index ->
            LibraryMediaItem(
                uid = Uuid.random(),
                uri = "file:///photo-$index.jpg",
                isVideo = false,
                timestamp = Instant.parse("2026-12-${(28 - index).toString().padStart(2, '0')}T12:00:00Z"),
                shape = shapes[index % shapes.size],
            )
        }
    private val picks = MultiSelectState()
    private val opened = mutableListOf<Uuid>()
    private var size by mutableStateOf(LibraryPhotoSize.Medium)

    private fun grid(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 411, height = 900) {
            setContent {
                LogDateTheme {
                    MediaThumbnailGrid(
                        groups = listOf(LibraryGridGroup(YearMonth(2026, 12), items)),
                        onItemClick = opened::add,
                        modifier = Modifier.testTag(GRID),
                        multiSelectState = picks,
                        photoSize = size,
                        onPhotoSizeChange = { size = it },
                    )
                }
            }
            test()
        }

    private fun ComposeUiTest.photo(index: Int) = onNodeWithContentDescription("December ${28 - index}, 2026", substring = true)

    private fun ComposeUiTest.boundsOf(index: Int): Rect = photo(index).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.pinchTo(factor: Float) {
        onNodeWithTag(GRID).performTouchInput {
            val apart = 80f
            pinch(
                start0 = center - Offset(apart, 0f),
                end0 = center - Offset(apart * factor, 0f),
                start1 = center + Offset(apart, 0f),
                end1 = center + Offset(apart * factor, 0f),
            )
        }
        waitForIdle()
    }

    @Test
    fun `photos keep their shapes and fill the row together`() =
        grid {
            val row = listOf(0, 1).map { boundsOf(it) }

            row.forEachIndexed { index, bounds -> assertTrue(abs(bounds.width / bounds.height - shapes[index]) < 0.05f) }
            assertEquals(row[0].top, row[1].top)
            assertEquals(0f, row[0].left)
            assertEquals(411f, boundsOf(2).right.coerceAtLeast(row[1].right))
        }

    @Test
    fun `pinching out draws bigger photos and pinching in smaller ones`() =
        grid {
            val medium = boundsOf(0).height
            pinchTo(1.5f)
            assertEquals(LibraryPhotoSize.Large, size)
            pinchTo(0.6f)
            assertEquals(LibraryPhotoSize.Medium, size)
            assertEquals(medium, boundsOf(0).height)
            pinchTo(0.6f)
            assertEquals(LibraryPhotoSize.Small, size)
        }

    @Test
    fun `the photo under the fingers stays under them`() =
        grid {
            onNodeWithTag(GRID).performTouchInput { swipeUp(startY = 700f, endY = 300f) }
            waitForIdle()
            val fingers = Offset(205f, 450f)
            val held = items.indices.first { index -> runCatching { boundsOf(index) }.getOrNull()?.contains(fingers) == true }

            pinchTo(1.5f)

            val bounds = boundsOf(held)
            assertTrue(fingers.y in bounds.top - 1..bounds.bottom + 1, "photo $held moved to $bounds")
        }

    @Test
    fun `a pinch neither opens nor picks the photos under it`() =
        grid {
            pinchTo(1.1f)
            pinchTo(1.5f)

            assertEquals(emptyList(), opened)
            assertFalse(picks.hasSelection)
            onNodeWithTag(GRID).performTouchInput { click() }
            assertEquals(1, opened.size)
        }

    @Test
    fun `the scroll wheel with Ctrl changes the size and without it scrolls`() =
        grid {
            onNodeWithTag(GRID).performMouseInput { scroll(1f) }
            waitForIdle()
            assertEquals(LibraryPhotoSize.Medium, size)

            onNodeWithTag(GRID).performKeyInput { keyDown(Key.CtrlLeft) }
            onNodeWithTag(GRID).performMouseInput {
                moveTo(center)
                scroll(-1f)
            }
            waitForIdle()
            assertEquals(LibraryPhotoSize.Large, size)
        }

    @Test
    fun `Ctrl with plus and minus changes the size again and again`() =
        grid {
            photo(0).requestFocus()

            fun press(key: Key) {
                onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(key) } }
                waitForIdle()
            }
            press(Key.Minus)
            assertEquals(LibraryPhotoSize.Small, size)
            press(Key.Equals)
            press(Key.Equals)
            assertEquals(LibraryPhotoSize.Large, size)
        }

    @Test
    fun `a screen reader can change the size from the month`() =
        grid {
            fun actions() =
                onNodeWithText("December 2026")
                    .fetchSemanticsNode()
                    .config
                    .getOrNull(SemanticsActions.CustomActions)
                    .orEmpty()

            assertEquals(listOf("Bigger photos", "Smaller photos"), actions().map { it.label })
            runOnIdle { actions().first().action() }
            waitForIdle()

            assertEquals(LibraryPhotoSize.Large, size)
            assertEquals(listOf("Smaller photos"), actions().map { it.label })
        }

    private companion object {
        const val GRID = "grid"
    }
}
