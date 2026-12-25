package app.logdate.ui.timeline.newstuff

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.platform.LocalReduceMotionOverride
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import app.logdate.ui.timeline.MomentUiState
import app.logdate.ui.timeline.TimelineDayUiState
import app.logdate.ui.timeline.TimelineLoadingState
import app.logdate.ui.timeline.TimelinePane
import app.logdate.ui.timeline.TimelineUiState
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import app.logdate.ui.workspace.LocalWorkspaceChromeHidden
import app.logdate.ui.workspace.WorkspaceDestination
import app.logdate.ui.workspace.WorkspaceScaffold
import kotlinx.datetime.LocalDate
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.uuid.Uuid

/** Offscreen renders verifying timeline scroll polish, sticky headers, and edge-to-edge bottom inset. */
@OptIn(ExperimentalTestApi::class)
class TimelineScrollPolishRendersTest {
    @Test fun chromeVisibleScrolledPastToday() {
        val directory = System.getenv("LOGDATE_TIMELINE_SCREENSHOT_DIR") ?: return
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, 1f),
                    LocalReduceMotionOverride provides true,
                    LocalToday provides LocalDate(2026, 12, 24),
                ) {
                    LogDateTheme(darkTheme = true, dynamicColor = false) {
                        val listState = rememberLazyListState()
                        LaunchedEffect(Unit) {
                            // Scroll past suggestion, today, and the gap item so "December 4" sits at the top with "Back to today" visible.
                            listState.scrollToItem(index = 4, scrollOffset = 0)
                        }
                        WorkspaceScaffold(
                            destinations =
                                listOf(
                                    WorkspaceDestination("timeline", "Timeline", Icons.Default.History),
                                    WorkspaceDestination("places", "Places", Icons.Default.LocationOn),
                                    WorkspaceDestination("journals", "Journals", Icons.Default.Book),
                                    WorkspaceDestination("library", "Library", Icons.Default.PhotoLibrary),
                                    WorkspaceDestination("rewind", "Rewind", Icons.Default.CalendarMonth),
                                ),
                            selectedKey = "timeline",
                            onSelect = {},
                            onCreate = {},
                            onSearch = {},
                        ) {
                            TimelinePane(
                                uiState = TimelineUiState(items = syntheticDays(), loadingState = TimelineLoadingState.Loaded),
                                onNewEntry = {},
                                onOpenDay = {},
                                listState = listState,
                            )
                        }
                    }
                }
            }
            waitForIdle()
            saveRender(directory, "timeline-chrome-visible.png")
        }
    }

    @Test fun chromeHiddenMidCardEdgeToEdge() {
        val directory = System.getenv("LOGDATE_TIMELINE_SCREENSHOT_DIR") ?: return
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, 1f),
                    LocalReduceMotionOverride provides true,
                    LocalToday provides LocalDate(2026, 12, 24),
                ) {
                    LogDateTheme(darkTheme = true, dynamicColor = false) {
                        val listState = rememberLazyListState()
                        LaunchedEffect(Unit) {
                            // Scroll into December 4's card so its sticky header pins and raises above scrolling content.
                            listState.scrollToItem(index = 4, scrollOffset = 68)
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Canvas)),
                        ) {
                            CompositionLocalProvider(
                                LocalWorkspaceChromeHidden provides true,
                                LocalWorkspaceBottomInset provides 24.dp,
                            ) {
                                TimelinePane(
                                    uiState = TimelineUiState(items = syntheticDays(), loadingState = TimelineLoadingState.Loaded),
                                    onNewEntry = {},
                                    onOpenDay = {},
                                    listState = listState,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            // Visual reference for the system gesture bar so we can verify content scrolls behind it.
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp)
                                    .width(108.dp)
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = 0.72f), RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }
            }
            waitForIdle()
            saveRender(directory, "timeline-chrome-hidden.png")
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.saveRender(
        directory: String,
        filename: String,
    ) {
        val outputFile = File(directory, filename)
        outputFile.parentFile.mkdirs()
        val image = onRoot().captureToImage()
        val pixels = image.toPixelMap()
        val output = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                output.setRGB(x, y, pixels[x, y].toArgb())
            }
        }
        ImageIO.write(output, "png", outputFile)
    }

    private fun syntheticDays(): List<TimelineDayUiState> =
        listOf(
            day(
                date = LocalDate(2026, 12, 24),
                text = "Wrapped up the morning walk early and picked up coffee before the rain started.",
                seed = 1,
            ),
            day(
                date = LocalDate(2026, 12, 4),
                text =
                    "Spent the afternoon packing boxes and reading through old notebooks on the floor. " +
                        "Found a postcard from last autumn tucked between two paperback chapters.",
                seed = 2,
            ),
            day(
                date = LocalDate(2026, 11, 29),
                text =
                    "Quiet Sunday at home cooking soup and reorganizing the bookshelf by height instead of author. " +
                        "It looked ridiculous at first, then somehow calmed down the whole room.",
                seed = 3,
            ),
            day(
                date = LocalDate(2026, 11, 26),
                text =
                    "Long train ride back after sunset with the window slightly frosted over. " +
                        "Listened to two albums straight through without checking my phone once.",
                seed = 4,
            ),
            day(
                date = LocalDate(2026, 11, 22),
                text =
                    "Met friends by the harbor for lunch and ended up staying until the streetlights flickered on. " +
                        "Walked home along the water while the fog rolled in slowly.",
                seed = 5,
            ),
            day(
                date = LocalDate(2026, 11, 21),
                text =
                    "Cleaned out the desk drawer and tested a fresh fountain pen on thick cream paper. " +
                        "Sketched out ideas for next spring's vegetable beds while the kettle boiled.",
                seed = 6,
            ),
            day(
                date = LocalDate(2026, 11, 18),
                text =
                    "Took a detour past the park after work and caught the last stretch of golden light across the pond. " +
                        "A heron stood completely still near the reeds for ten straight minutes.",
                seed = 7,
            ),
        )

    private fun day(
        date: LocalDate,
        text: String,
        seed: Int,
    ): TimelineDayUiState =
        TimelineDayUiState(
            summary = "",
            date = date,
            moments =
                listOf(
                    MomentUiState(
                        id = "moment-$seed",
                        label = "",
                        textSnippet = text,
                        textNoteId = Uuid.parse("00000000-0000-0000-0000-00000000000$seed"),
                        isHero = true,
                    ),
                ),
        )
}
