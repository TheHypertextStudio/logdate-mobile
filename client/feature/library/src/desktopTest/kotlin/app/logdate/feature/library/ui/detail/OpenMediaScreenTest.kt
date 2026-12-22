@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpRect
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class OpenMediaScreenTest {
    private val journal = JournalReference(Uuid.random(), "Winter")
    private val items =
        listOf("First day home", "").mapIndexed { index, words ->
            MediaViewerItem(
                uid = Uuid.random(),
                uri = "missing-photo-$index",
                isVideo = false,
                caption = words,
                capturedAt = Instant.parse("2026-12-1${index + 4}T12:00:00Z"),
                shape = 1f,
            )
        }
    private var current by mutableStateOf(0)
    private var openedDay: LocalDate? = null
    private var openedJournal: Uuid? = null
    private var shared: String? = null
    private var printed: Pair<String, LocalDate?>? = null
    private var backs = 0

    @Test
    fun swipingMovesBetweenPhotosAndBack() =
        openPhoto {
            onNodeWithTag(OpenMediaTags.PAGER).performTouchInput { swipeLeft() }
            waitForIdle()
            assertEquals(1, current)
            onNodeWithTag(OpenMediaTags.PAGER).performTouchInput { swipeRight() }
            waitForIdle()
            assertEquals(0, current)
        }

    @Test
    fun wordsAndDateSitOnThePhotoAndTheDateOpensThatDay() =
        openPhoto {
            val photo = onNodeWithContentDescription("Photo, First day home", substring = true).getBoundsInRoot()
            val words = onNodeWithTag(OpenMediaTags.WORDS).getBoundsInRoot()
            assertTrue(words.top > photo.top && words.bottom <= photo.bottom, "Words belong on the photo, not under it")

            onNodeWithText("Ocean Beach", substring = true).performClick()
            assertEquals(LocalDate(2026, 12, 14), openedDay)
        }

    @Test
    fun aTapShowsThePhotoAloneAndAnotherBringsTheWordsBack() =
        openPhoto {
            tapPhoto()
            onAllNodesWithTag(OpenMediaTags.WORDS).assertCountEquals(0)
            onAllNodesWithContentDescription("Back to library").assertCountEquals(0)
            tapPhoto()
            onNodeWithTag(OpenMediaTags.WORDS).assertIsDisplayed()
            onNodeWithContentDescription("Back to library").assertIsDisplayed()
        }

    @Test
    fun shareHandsOverTheOpenPhoto() =
        openPhoto {
            onNodeWithTag(OpenMediaTags.SHARE).performClick()
            assertEquals("missing-photo-0", shared)
        }

    @Test
    fun printHandsOverTheOpenPhotoAndItsDay() =
        openPhoto(canPrint = true) {
            onNodeWithContentDescription("Print postcard").performClick()
            assertEquals("missing-photo-0" to LocalDate(2026, 12, 14), printed)
        }

    @Test
    fun printIsNotOfferedWhileItIsOff() = openPhoto { onAllNodesWithContentDescription("Print postcard").assertCountEquals(0) }

    @Test
    fun shareIsNotOfferedWhereTheDeviceCannotShare() =
        openPhoto(canShare = false) { onAllNodesWithTag(OpenMediaTags.SHARE).assertCountEquals(0) }

    @Test
    fun aFailedShareSaysWhatToDo() =
        openPhoto(problem = "Couldn't share. Try again.") {
            onNodeWithText("Couldn't share. Try again.").assertIsDisplayed()
        }

    @Test
    fun detailsOpenOverThePhotoWithItsJournals() =
        openPhoto {
            onNodeWithContentDescription("Details").performClick()
            onNodeWithText("Winter").performClick()
            assertEquals(journal.id, openedJournal)
            onNodeWithContentDescription("Close details").performClick()
            onAllNodesWithTag(OpenMediaTags.DETAILS).assertCountEquals(0)
        }

    @Test
    fun arrowKeysMoveAndEscapeGoesBack() =
        openPhoto {
            onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
            assertEquals(1, current)
            onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            waitForIdle()
            assertEquals(0, current)
            onRoot().performKeyInput { pressKey(Key.Escape) }
            assertEquals(1, backs)
        }

    @Test
    fun movingOnFromAZoomedPhotoBringsTheButtonsBack() =
        openPhoto {
            onNodeWithContentDescription("Zoom in").performClick()
            waitForIdle()
            onAllNodesWithContentDescription("Back to library").assertCountEquals(0)
            onNodeWithTag(OpenMediaTags.PAGER).performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
            assertEquals(1, current)
            onNodeWithContentDescription("Back to library").assertIsDisplayed()
            onNodeWithTag(OpenMediaTags.PAGER).performTouchInput { swipeRight() }
            waitForIdle()
            assertEquals(0, current)
        }

    @Test
    fun aChoiceMadeWhileThePageWasOffScreenWins() =
        runDesktopComposeUiTest {
            val (first, second) = items.map { it.uid }
            val shown = MutableStateFlow(first)
            var chosen by mutableStateOf(second)
            val reported = mutableListOf<Uuid>()
            setContent {
                KeepGridInStep(shown, chosen, { shown.value = it }) {
                    reported += it
                    chosen = it
                }
            }
            waitForIdle()
            assertEquals(second, shown.value)
            assertTrue(first !in reported, "The page undid the choice")

            shown.value = first
            waitForIdle()
            assertEquals(first, chosen, "A swipe on the page moves the mark in the grid")
        }

    @Test
    fun halfFoldedLikeABookNothingSitsOnTheFold() =
        openPhoto(841, 701, hinge(FoldableHingeOrientation.Vertical, 841, 701)) {
            val (photo, details) = halves()
            assertTrue(photo.right <= 420.dp || photo.left >= 420.dp, "The photo crosses the fold: $photo")
            assertTrue(details.right <= 420.dp || details.left >= 420.dp, "The details cross the fold: $details")
            assertTrue((photo.left < 420.dp) != (details.left < 420.dp), "Each half holds one of them")
        }

    @Test
    fun halfFoldedLikeALaptopThePhotoStandsAboveTheFold() =
        openPhoto(701, 841, hinge(FoldableHingeOrientation.Horizontal, 701, 841)) {
            val (photo, details) = halves()
            assertTrue(photo.bottom <= 420.dp, "The photo belongs on the upright half: $photo")
            assertTrue(details.top >= 420.dp, "The details belong on the flat half: $details")
        }

    private fun DesktopComposeUiTest.halves(): Pair<DpRect, DpRect> =
        onNodeWithTag(OpenMediaTags.PAGER).getBoundsInRoot() to onNodeWithTag(OpenMediaTags.DETAILS).getBoundsInRoot()

    private fun DesktopComposeUiTest.tapPhoto() {
        onNodeWithTag(OpenMediaTags.PAGER).performTouchInput { swipe(center, center, durationMillis = 20) }
        // A second tap soon after would zoom, so a tap counts once that can no longer happen.
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
    }

    private fun hinge(
        orientation: FoldableHingeOrientation,
        width: Int,
        height: Int,
    ): FoldableLayoutInfo {
        val vertical = orientation == FoldableHingeOrientation.Vertical
        val bounds =
            if (vertical) {
                FoldableHingeBounds(420.dp, 0.dp, 420.dp, height.dp, 0.dp, height.dp)
            } else {
                FoldableHingeBounds(0.dp, 420.dp, width.dp, 420.dp, width.dp, 0.dp)
            }
        return FoldableLayoutInfo(
            true,
            if (vertical) FoldablePosture.Book else FoldablePosture.Tabletop,
            FoldableHingeInfo(orientation, FoldableHingeState.HalfOpened, FoldableOcclusionType.None, bounds, isSeparating = true),
        )
    }

    private fun openPhoto(
        width: Int = 411,
        height: Int = 891,
        fold: FoldableLayoutInfo = FoldableLayoutInfo(),
        canShare: Boolean = true,
        canPrint: Boolean = false,
        problem: String? = null,
        check: DesktopComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent { provideFoldableLayoutInfo(fold) { LogDateTheme { OpenPhoto(canShare, canPrint, problem) } } }
        waitForIdle()
        check()
    }

    @Composable
    private fun OpenPhoto(
        canShare: Boolean,
        canPrint: Boolean,
        problem: String?,
    ) {
        val item = items[current]
        MediaDetailContent(
            state =
                MediaDetailUiState.ImageContent(
                    mediaId = item.uid,
                    mediaRef = item.uri,
                    createdAt = requireNotNull(item.capturedAt),
                    location = null,
                    locationDisplayName = "Ocean Beach",
                    journals = listOf(journal),
                ),
            viewerState = MediaViewerState(current, items.size, items),
            onBack = { backs++ },
            onSelectMedia = { current = it },
            onNavigateToJournal = { openedJournal = it },
            onOpenDay = { openedDay = it },
            onShare = if (canShare) ({ shared = it }) else null,
            onPrintPhoto = if (canPrint) ({ uri, day -> printed = uri to day }) else null,
            problem = problem,
        )
    }
}
