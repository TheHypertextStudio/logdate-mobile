package app.logdate.feature.library.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeWithVelocity
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.ui.platform.LocalReduceMotionOverride
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Scrolling fast shrinks photos to months and years, and they grow back where the scroll comes to rest. */
@OptIn(ExperimentalTestApi::class)
class FastScrollZoomTest {
    private val opened = mutableListOf<Uuid>()

    // Four years with a photo a day for the first 28 days of each month, newest first.
    private val groups =
        (2026 downTo 2023).flatMap { year ->
            (12 downTo 1).map { month ->
                LibraryGridGroup(
                    YearMonth(year, month),
                    (28 downTo 1).map { day ->
                        LibraryMediaItem(
                            uid = Uuid.random(),
                            uri = "file:///$year-$month-$day.jpg",
                            isVideo = false,
                            timestamp = Instant.parse("$year-${two(month)}-${two(day)}T12:00:00Z"),
                            shape = SHAPES[day % SHAPES.size],
                        )
                    },
                )
            }
        }

    @Test
    fun `an ordinary flick only scrolls`() =
        grid {
            flick(velocity = 2_000f)
            repeat(20) {
                mainClock.advanceTimeBy(50)
                onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
            }
        }

    @Test
    fun `a hard flick names where it is and grows back once it rests`() =
        grid {
            flick(velocity = 7_500f)
            mainClock.advanceTimeBy(400)
            onNodeWithTag(FastScrollZoomTags.PLACE).assertIsDisplayed()

            mainClock.autoAdvance = true
            waitForIdle()

            onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
            onNodeWithTag(GRID).performTouchInput { click() }
            waitForIdle()
            assertTrue(openedMonth() != groups.first().title, "It gets further than the same flick over full-size photos")
        }

    @Test
    fun `a tap while zoomed out grows that photo instead of opening one`() =
        grid {
            flick(velocity = 7_500f)
            mainClock.advanceTimeBy(700)
            val month = shownPlace()
            onNodeWithTag(GRID).performTouchInput { click(TOP) }
            mainClock.advanceTimeBy(1_000)

            onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
            assertEquals(emptyList(), opened)
            onNodeWithTag(GRID).performTouchInput { click(TOP) }
            mainClock.advanceTimeBy(1_000)
            assertEquals(month, openedMonth(), "The photo that was tapped is under the finger")
        }

    @Test
    fun `an even harder flick goes by years`() =
        grid {
            flick(velocity = 14_000f)
            mainClock.autoAdvance = true
            waitForIdle()

            onNodeWithTag(GRID).performTouchInput { click() }
            waitForIdle()
            val month = groups.indexOfFirst { it.title == openedMonth() }
            assertTrue(month >= 12, "Only got $month months back")
        }

    @Test
    fun `with reduced motion it only scrolls`() =
        grid(reduceMotion = true) {
            flick(velocity = 7_500f)
            mainClock.advanceTimeBy(400)
            onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
        }

    @Test
    fun `a Library that nearly fits on screen only scrolls`() =
        grid(groups.take(1)) {
            flick(velocity = 7_500f)
            mainClock.advanceTimeBy(400)
            onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
        }

    @Test
    fun `turned off it only scrolls`() =
        grid(enabled = false) {
            flick(velocity = 7_500f)
            mainClock.advanceTimeBy(400)
            onNodeWithTag(FastScrollZoomTags.PLACE).assertDoesNotExist()
        }

    private fun ComposeUiTest.shownPlace(): LibraryGroupTitle? {
        val words = onNodeWithTag(FastScrollZoomTags.PLACE).fetchSemanticsNode()
        val shown = words.config[SemanticsProperties.Text].single().text
        return groups.first { it.title.words(Color.Black, "").text == shown }.title
    }

    private fun openedMonth(): LibraryGroupTitle? = groups.single { group -> group.items.any { it.uid == opened.single() } }.title

    private fun ComposeUiTest.flick(velocity: Float) {
        mainClock.autoAdvance = false
        onNodeWithTag(GRID).performTouchInput {
            swipeWithVelocity(
                start = Offset(200f, 800f),
                end = Offset(200f, 300f),
                endVelocity = velocity,
                durationMillis =
                    if (velocity >
                        8_000f
                    ) {
                        60
                    } else {
                        120
                    },
            )
        }
    }

    private fun grid(
        groups: List<LibraryGridGroup> = this.groups,
        enabled: Boolean = true,
        reduceMotion: Boolean = false,
        test: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = 411, height = 900) {
        setContent {
            CompositionLocalProvider(LocalReduceMotionOverride provides reduceMotion) {
                LogDateTheme {
                    MediaThumbnailGrid(
                        groups = groups,
                        onItemClick = opened::add,
                        modifier = Modifier.testTag(GRID),
                        shrinksWhenFast = enabled,
                    )
                }
            }
        }
        waitForIdle()
        // The small layouts are worked out on another thread, which the test clock doesn't wait for.
        repeat(20) {
            Thread.sleep(LAYOUT_MS / 20)
            mainClock.advanceTimeByFrame()
        }
        waitForIdle()
        test()
    }

    private fun two(number: Int) = number.toString().padStart(2, '0')

    private companion object {
        const val GRID = "grid"
        val TOP = Offset(200f, 20f)
        const val LAYOUT_MS = 300L
        val SHAPES = listOf(0.75f, 1.33f, 1f, 1.78f)
    }
}
