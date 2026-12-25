@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.text.toUiText
import app.logdate.feature.rewind.ui.ImageRewindPanelUiState
import app.logdate.feature.rewind.ui.RewindDetailUiState
import app.logdate.feature.rewind.ui.RewindScreenContent
import app.logdate.feature.rewind.ui.SubtitledRewindPanelUiState
import app.logdate.feature.rewind.ui.detail.RewindDetailScreenContent
import app.logdate.feature.rewind.ui.overview.RewindHistoryUiState
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindOverviewScreenUiState
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.platform.LocalReduceMotionOverride
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class)
class RewindCurrentWeekInteractionTest {
    @Test
    fun currentWeekCanBeSelectedUpdatedAndOpenedWithoutLosingTheSavedStory() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val period = mutableStateOf(RewindOverviewPeriod.PreviousWeek)
            val state = mutableStateOf(ready())
            var updates = 0
            var opened: Uuid? = null
            setContent {
                SampleDay {
                    RewindScreenContent(
                        state.value,
                        onOpenRewind = { opened = it.id },
                        selectedPeriod = period.value,
                        today = SAMPLE_TODAY,
                        onSelectPeriod = { period.value = it },
                        onRefreshCurrentWeek = {
                            updates++
                            state.value = state.value.copy(isRefreshing = true)
                        },
                    )
                }
            }
            onNodeWithContentDescription("Show all weeks").performClick()
            onNodeWithText("This week so far").performClick()
            onNodeWithText("Update Rewind").assertDoesNotExist()
            onNodeWithText("Include latest memories").assertDoesNotExist()
            onNodeWithContentDescription("Rewind options").performClick()
            onNodeWithText("Include latest memories").performClick()
            onNodeWithText("Including latest memories…").assertIsDisplayed()
            onNodeWithText("Play Rewind").assertIsDisplayed()
            assertEquals(1, updates)
            runOnUiThread { state.value = state.value.copy(isRefreshing = false, refreshFailed = true) }
            onNodeWithText("Couldn't include the latest memories. Your saved Rewind is still available.").assertIsDisplayed()
            onNodeWithText("Play Rewind").assertIsDisplayed()
            onNodeWithText("Play Rewind").performClick()
            assertEquals(state.value.mostRecentRewind.rewindId, opened)
        }

    @Test
    fun emptyPreviousWeekLeadsToCurrentWeekAndThenMemoryCreation() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val period = mutableStateOf(RewindOverviewPeriod.PreviousWeek)
            var creations = 0
            setContent {
                SampleDay {
                    RewindScreenContent(
                        RewindOverviewScreenUiState.NotReady(emptyList()),
                        onOpenRewind = {},
                        selectedPeriod = period.value,
                        today = SAMPLE_TODAY,
                        onSelectPeriod = { period.value = it },
                        onCreateMemory = { creations++ },
                    )
                }
            }
            onNodeWithText("This week so far").performClick()
            onNodeWithText("Add a memory").performClick()
            assertEquals(1, creations)
        }

    @Test
    fun weeksRemainScrollableAndOpenTheWeekUnderTheMemory() =
        runDesktopComposeUiTest(width = 1440, height = 1000) {
            val narrow = mutableStateOf(false)
            val olderId = Uuid.parse("00000000-0000-0000-0000-000000000045")
            var opened: Uuid? = null
            setContent {
                SampleDay {
                    Box {
                        RewindScreenContent(
                            ready().copy(
                                pastRewinds =
                                    listOf(
                                        RewindHistoryUiState(
                                            uid = olderId,
                                            title = "October 19–25",
                                            label = "Last week",
                                            startDate = LocalDate(2026, 10, 19),
                                            endDate = LocalDate(2026, 10, 25),
                                            message = "",
                                            memories = listOf(RewindSceneMemory.Writing("We spent Saturday on the trail.")),
                                        ),
                                    ),
                            ),
                            onOpenRewind = { opened = it.id },
                            selectedPeriod = RewindOverviewPeriod.ThisWeek,
                            today = SAMPLE_TODAY,
                            onSelectPeriod = {},
                            modifier = Modifier.size(if (narrow.value) 411.dp else 1280.dp, if (narrow.value) 891.dp else 800.dp),
                        )
                    }
                }
            }
            onNode(hasScrollAction()).performScrollToNode(hasText("We spent Saturday on the trail."))
            onNodeWithText("We spent Saturday on the trail.").assertIsDisplayed().performClick()
            assertEquals(olderId, opened)
            runOnUiThread { narrow.value = true }
            onNode(hasScrollAction()).performScrollToNode(hasText("We spent Saturday on the trail."))
            onNodeWithText("We spent Saturday on the trail.").assertIsDisplayed()
            onNodeWithContentDescription("Show all weeks").performClick()
            onNodeWithText("This week so far").performClick()
            onNodeWithText("October 26 – October 28").assertIsDisplayed()
            assertEquals(olderId, opened, "Jumping through weeks must not automatically open playback")
        }

    @Test
    fun pullingDownOpensTheGridAndAWeekInItReturnsToThatWeek() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var opened: Uuid? = null
            setContent {
                SampleDay {
                    RewindScreenContent(
                        ready().copy(pastRewinds = history()),
                        onOpenRewind = { opened = it.id },
                        selectedPeriod = RewindOverviewPeriod.ThisWeek,
                        today = SAMPLE_TODAY,
                        onSelectPeriod = {},
                        firstDayOfWeek = DayOfWeek.MONDAY,
                    )
                }
            }
            onNode(hasScrollAction()).performTouchInput { swipeDown(startY = top + 20f, endY = top + 60f) }
            onNodeWithTag("rewind_grid").assertDoesNotExist()
            onNode(hasScrollAction()).performTouchInput { swipeDown(startY = top + 20f, endY = top + 400f) }
            onNodeWithTag("rewind_grid").assertIsDisplayed()
            onNodeWithText("This week so far").assertIsDisplayed()
            onNodeWithTag("rewind_grid").performScrollToNode(hasText("August\u00A017 – August\u00A023"))
            onNodeWithText("August\u00A017 – August\u00A023").performClick()
            onNodeWithTag("rewind_grid").assertDoesNotExist()
            onNodeWithText("Tomatoes from the garden").assertIsDisplayed()
            assertEquals(null, opened, "Choosing a week must not open playback")
        }

    @Test
    fun aWeekMovesBetweenItsCoverAndTheGrid() =
        browsingMotion { frame ->
            val coverWidth = coverWidths().max()
            assertTitleTravels {
                onNodeWithContentDescription("Show all weeks").performClick()
                assertResizes(coverWidth, "to-grid", frame)
            }
            val tileWidth = coverWidths().max()
            assertTrue(tileWidth < coverWidth / 1.5f, "A cover in the grid is $tileWidth wide, a large one $coverWidth")
            onNodeWithText("The table arrives Tuesday. We ate on the floor.").performClick()
            assertResizes(coverWidth, "to-cover", frame)
            onNodeWithText("Dinner on the floor").assertIsDisplayed()
        }

    @Test
    fun aPulledCoverLeavesFromWhereItWasPulledTo() =
        browsingMotion { frame ->
            val coverWidth = coverWidths().max()
            val titleWidth = titleWidths().single()
            onNode(hasScrollAction()).performTouchInput {
                down(Offset(centerX, top + 20f))
                repeat(20) { moveBy(Offset(0f, 20f)) }
            }
            mainClock.advanceTimeByFrame()
            frame("pull-held")
            val pulled = titleBounds().single()
            assertTrue(pulled.width / titleWidth in 0.8f..0.88f, "Pulling drew the title ${pulled.width} wide, from $titleWidth")
            onNode(hasScrollAction()).performTouchInput { up() }
            repeat(3) { step ->
                mainClock.advanceTimeByFrame()
                frame("pull-release-${step + 1}")
                // The first frames after letting go have barely moved, so a bigger change is a jump.
                val titles = titleBounds()
                val moved =
                    titles.minOf { maxOf(abs(it.left - pulled.left), abs(it.top - pulled.top), abs(it.width - pulled.width)) }
                assertTrue(moved < 16f, "The title jumped from $pulled to $titles when the cover was let go")
            }
            assertResizes(coverWidth, "pull", frame)
            onNodeWithTag("rewind_grid").assertIsDisplayed()
        }

    @Test
    fun aCoverGrowsIntoItsStoryAndShrinksBack() {
        val opened = mutableStateOf(false)
        browsingMotion(
            surface = { overview ->
                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        AnimatedContent(opened.value, transitionSpec = { fadeIn() togetherWith fadeOut() }) { showsStory ->
                            CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                if (showsStory) Story() else overview()
                            }
                        }
                    }
                }
            },
            onOpenRewind = { opened.value = true },
        ) { frame ->
            val titleWidth = titleWidths().single()
            assertTitleTravels {
                onAllNodesWithText("Play Rewind").onFirst().performClick()
                val opening = stepThrough("open-story", frame) { titleWidths().also { seenTitles += titleBounds() } }
                assertTrue(opening.any { it > titleWidth * 1.03f }, "The cover never grew past $titleWidth: ${opening.distinct()}")
            }
            onNodeWithText("3 entries").assertIsDisplayed()
            runOnUiThread { opened.value = false }
            val closing = stepThrough("close-story", frame) { titleWidths() }
            assertTrue(closing.any { it > titleWidth * 1.03f }, "The story never shrank to $titleWidth: ${closing.distinct()}")
            onAllNodesWithText("Play Rewind").onFirst().assertIsDisplayed()
        }
    }

    @Composable
    private fun Story() {
        RewindDetailScreenContent(
            uiState =
                RewindDetailUiState.Success(
                    listOf(
                        SubtitledRewindPanelUiState(title = "A little room to breathe", subtitle = "3 entries".toUiText()),
                        ImageRewindPanelUiState(
                            sourceId = Uuid.parse("00000000-0000-0000-0000-000000000051"),
                            timestamp = Instant.parse("2026-10-27T15:00:00Z"),
                            imageUri = samplePhoto("workspace_sample_photo.jpg"),
                            caption = "The long way home",
                            dateFormatted = "Tuesday, October 27".toUiText(),
                        ),
                    ),
                ),
            onExitRewind = {},
            rewindId = ready().mostRecentRewind.rewindId,
            externalPause = true,
        )
    }

    /** Runs [check] with animations on and the clock held, so each step can look at the frames between two views. */
    private fun browsingMotion(
        surface: @Composable (overview: @Composable () -> Unit) -> Unit = { it() },
        onOpenRewind: () -> Unit = {},
        check: ComposeUiTest.(frame: (String) -> Unit) -> Unit,
    ) = runDesktopComposeUiTest(width = 411, height = 891) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalReduceMotionOverride provides false) {
                SampleDay {
                    surface {
                        RewindScreenContent(
                            remember { ready().copy(pastRewinds = history()) },
                            onOpenRewind = { onOpenRewind() },
                            selectedPeriod = RewindOverviewPeriod.ThisWeek,
                            today = SAMPLE_TODAY,
                            onSelectPeriod = {},
                            firstDayOfWeek = DayOfWeek.MONDAY,
                        )
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        check { name -> saveCapture("motion/$name", settle = false) }
    }

    /** Steps through a switch and fails unless a cover is seen partway between the grid's size and [coverWidth]. */
    private fun ComposeUiTest.assertResizes(
        coverWidth: Float,
        name: String,
        frame: (String) -> Unit,
    ) {
        val widths = stepThrough(name, frame) { coverWidths().also { seenTitles += titleBounds() } }
        assertTrue(widths.any { it in coverWidth * 0.6f..coverWidth * 0.8f }, "No cover changed size in $name: ${widths.distinct()}")
    }

    /** Every place this week's title was drawn during the last switch. */
    private val seenTitles = mutableListOf<Rect>()

    /** Runs a [switch] and fails unless this week's title is seen partway between where it starts and where it ends. */
    private fun ComposeUiTest.assertTitleTravels(switch: () -> Unit) {
        val start = titleBounds().single()
        seenTitles.clear()
        switch()
        val end = titleBounds().single()
        val travelled = seenTitles.map { (it.top - start.top) / (end.top - start.top) }
        assertTrue(travelled.any { it in 0.25f..0.75f }, "The title went from $start to $end without moving between them: $travelled")
    }

    /** Everything [measure] sees while the clock moves on by about 0.8 seconds. */
    private fun ComposeUiTest.stepThrough(
        name: String,
        frame: (String) -> Unit,
        measure: () -> List<Float>,
    ): List<Float> =
        (1..MOTION_STEPS).flatMap { step ->
            mainClock.advanceTimeBy(MOTION_STEP_MILLIS)
            frame("$name-${step.toString().padStart(2, '0')}")
            measure()
        }

    /** How wide this week's title is drawn, wherever it shows. */
    private fun ComposeUiTest.titleWidths(): List<Float> = titleBounds().map { it.width }

    private fun ComposeUiTest.titleBounds(): List<Rect> =
        onAllNodesWithText("A little room to breathe", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun ComposeUiTest.coverWidths(): List<Float> =
        onAllNodesWithTag("rewind_cover").fetchSemanticsNodes().map { it.boundsInRoot.width }

    @Test
    fun coversKeepTheirProportionsInEveryWindow() {
        listOf(411 to 891, 320 to 640, 891 to 411, 640 to 360, 673 to 841, 841 to 673, 800 to 1280, 1280 to 800, 1600 to 1000, 500 to 500)
            .forEach { (width, height) ->
                runDesktopComposeUiTest(width = width, height = height) {
                    setContent {
                        CompositionLocalProvider(LocalDensity provides Density(1f)) {
                            SampleDay {
                                RewindScreenContent(
                                    ready().copy(pastRewinds = history()),
                                    onOpenRewind = {},
                                    selectedPeriod = RewindOverviewPeriod.ThisWeek,
                                    today = SAMPLE_TODAY,
                                    onSelectPeriod = {},
                                )
                            }
                        }
                    }
                    assertCoverProportions("covers in $width x $height")
                    onNodeWithContentDescription("Show all weeks").performClick()
                    assertCoverProportions("grid in $width x $height")
                }
            }
    }

    private fun ComposeUiTest.assertCoverProportions(where: String) {
        waitForIdle()
        val covers = onAllNodesWithTag("rewind_cover").fetchSemanticsNodes()
        assertTrue(covers.isNotEmpty(), "No $where")
        covers.forEach { cover ->
            val proportions = cover.size.width.toFloat() / cover.size.height
            assertTrue(proportions in 0.55f..0.76f, "$where are ${cover.size}, which is $proportions")
        }
    }

    @Test fun gridPhone() = gridCapture("grid-phone", 411, 891)

    @Test fun gridDarkPhone() = gridCapture("grid-dark-phone", 411, 891, dark = true)

    @Test fun gridLandscape() = gridCapture("grid-landscape", 891, 411)

    @Test fun gridTablet() = gridCapture("grid-tablet", 1280, 800)

    @Test fun gridLargeText() = gridCapture("grid-large-text", 411, 891, fontScale = 2f)

    @Test fun gridRightToLeft() = gridCapture("grid-rtl", 411, 891, rtl = true)

    @Test fun historyLandscape() = populatedCapture("history-landscape", 891, 411, history = history())

    @Test fun historyLandscapeLargeText() = populatedCapture("history-landscape-large-text", 891, 411, 2f, history = history())

    @Test fun historyTablet() = populatedCapture("history-tablet", 1280, 800, history = history())

    @Test fun historyFoldable() = populatedCapture("history-foldable", 841, 673, history = history())

    @Test fun historySmallWindow() = populatedCapture("history-small-window", 500, 500, history = history())

    @Test fun phone() = populatedCapture("phone", 411, 891)

    @Test fun tablet() = populatedCapture("tablet", 1280, 800)

    @Test fun desktop() = populatedCapture("desktop", 1600, 1000)

    @Test fun tabletPortrait() = populatedCapture("tablet-portrait", 800, 1280)

    @Test fun desktopLargeText() = populatedCapture("desktop-large-text", 1440, 900, fontScale = 2f)

    @Test fun darkPhone() = populatedCapture("dark-phone", 411, 891, dark = true)

    @Test fun compactPhone() = populatedCapture("compact-phone", 320, 640)

    @Test fun landscape() = populatedCapture("landscape", 891, 411)

    @Test fun largeText() = populatedCapture("large-text", 411, 891, fontScale = 2f)

    @Test fun textOnlyPhone() = populatedCapture("text-only-phone", 411, 891, textOnly = true)

    @Test fun textOnlyTablet() = populatedCapture("text-only-tablet", 1280, 800, textOnly = true)

    @Test fun textOnlyLargeText() = populatedCapture("text-only-large-text", 411, 891, fontScale = 2f, textOnly = true)

    @Test fun rightToLeft() = populatedCapture("rtl", 411, 891, rtl = true)

    private fun populatedCapture(
        name: String,
        width: Int,
        height: Int,
        fontScale: Float = 1f,
        dark: Boolean = false,
        rtl: Boolean = false,
        textOnly: Boolean = false,
        history: List<RewindHistoryUiState> = emptyList(),
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                SampleDay(dark = dark) {
                    RewindScreenContent(
                        ready().let { state ->
                            if (textOnly) {
                                state.copy(
                                    mostRecentRewind =
                                        state.mostRecentRewind.copy(
                                            heroImageUri = null,
                                            highlightedQuote = "I took the long way home and stopped by the park.",
                                            memories =
                                                listOf(
                                                    RewindSceneMemory.Writing("I took the long way home and stopped by the park."),
                                                    RewindSceneMemory.Writing("A slower start. The walk was worth keeping."),
                                                ),
                                        ),
                                )
                            } else {
                                state.copy(pastRewinds = history)
                            }
                        },
                        onOpenRewind = {},
                        selectedPeriod = RewindOverviewPeriod.ThisWeek,
                        today = SAMPLE_TODAY,
                        onSelectPeriod = {},
                        onRefreshCurrentWeek = {},
                    )
                }
            }
        }
        onNodeWithText("A little room to breathe").assertIsDisplayed()
        onNodeWithText("3 entries").assertDoesNotExist()
        onNodeWithContentDescription("Rewind options").assertIsDisplayed()
        onNodeWithText("Update Rewind").assertDoesNotExist()
        saveCapture(name)
    }

    private fun gridCapture(
        name: String,
        width: Int,
        height: Int,
        fontScale: Float = 1f,
        dark: Boolean = false,
        rtl: Boolean = false,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                SampleDay(dark = dark) {
                    RewindScreenContent(
                        ready().copy(pastRewinds = history()),
                        onOpenRewind = {},
                        selectedPeriod = RewindOverviewPeriod.ThisWeek,
                        today = SAMPLE_TODAY,
                        onSelectPeriod = {},
                        onRefreshCurrentWeek = {},
                    )
                }
            }
        }
        onNodeWithContentDescription("Show all weeks").performClick()
        onNodeWithText("This week so far").assertIsDisplayed()
        onNodeWithContentDescription("Show large covers").assertIsDisplayed()
        saveCapture(name)
    }

    private fun ComposeUiTest.saveCapture(
        name: String,
        settle: Boolean = true,
    ) {
        val outputRoot = System.getenv("LOGDATE_REWIND_CAPTURE_DIR") ?: return
        if (settle) {
            mainClock.advanceTimeBy(1000)
            waitForIdle()
        }
        val image = onRoot().captureToImage()
        val pixels = image.toPixelMap()
        val output = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) for (x in 0 until image.width) output.setRGB(x, y, pixels[x, y].toArgb())
        val file = File(outputRoot, "$name.png")
        file.parentFile.mkdirs()
        check(ImageIO.write(output, "png", file))
    }

    /** Seven older weeks: photos, words and a voice memory. */
    private fun history(): List<RewindHistoryUiState> {
        val photo = samplePhoto("workspace_sample_photo.jpg")
        return listOf(
            Triple("Rain on the ferry", LocalDate(2026, 10, 19), RewindSceneMemory.Visual(photo)),
            Triple(
                "Dinner on the floor",
                LocalDate(2026, 10, 12),
                RewindSceneMemory.Writing("The table arrives Tuesday. We ate on the floor."),
            ),
            Triple("First cold morning", LocalDate(2026, 9, 28), RewindSceneMemory.Visual(photo)),
            Triple(
                "The long bike ride",
                LocalDate(2026, 9, 14),
                RewindSceneMemory.Recording(42_000, "We made it to the lighthouse before sunset."),
            ),
            Triple("Two trains north", LocalDate(2026, 9, 7), RewindSceneMemory.Visual(photo)),
            Triple(
                "Tomatoes from the garden",
                LocalDate(2026, 8, 17),
                RewindSceneMemory.Writing("Picked the first ones before breakfast."),
            ),
            Triple("A house full of people", LocalDate(2026, 8, 3), RewindSceneMemory.Visual(photo)),
        ).map { (title, start, memory) ->
            RewindHistoryUiState(
                uid = Uuid.random(),
                title = title,
                label = "",
                startDate = start,
                endDate = LocalDate.fromEpochDays(start.toEpochDays() + 6),
                message = "",
                memories = listOf(memory),
            )
        }
    }

    private fun samplePhoto(name: String) = File("../android-main/src/debug/res/drawable/$name").toURI().toString()

    private fun ready() =
        RewindOverviewScreenUiState.Ready(
            pastRewinds = emptyList(),
            mostRecentRewind =
                RewindPreviewUiState(
                    rewindId = Uuid.parse("00000000-0000-0000-0000-000000000044"),
                    label = "This week so far",
                    title = "A little room to breathe",
                    message = "A quiet walk and a slower morning.",
                    start = LocalDate(2026, 10, 26),
                    end = LocalDate(2026, 10, 28),
                    rewindAvailable = true,
                    entryCount = 3,
                    photoCount = 1,
                    audioCount = 1,
                    memories =
                        listOf(
                            RewindSceneMemory.Visual(
                                samplePhoto("workspace_sample_photo.jpg"),
                            ),
                            RewindSceneMemory.Writing("I took the long way home and stopped by the park."),
                            RewindSceneMemory.Recording(42000, "A few thoughts from the walk home."),
                        ),
                    heroImageUri = samplePhoto("workspace_sample_photo.jpg"),
                ),
        )

    /** Draws on a day inside the sample weeks, so "last week" is one of them whenever the test runs. */
    @Composable
    private fun SampleDay(
        dark: Boolean = false,
        content: @Composable () -> Unit,
    ) = CompositionLocalProvider(LocalToday provides SAMPLE_TODAY) { LogDateTheme(darkTheme = dark, content = content) }

    private companion object {
        val SAMPLE_TODAY = LocalDate(2026, 10, 28)
        const val MOTION_STEPS = 24
        const val MOTION_STEP_MILLIS = 32L
    }
}
