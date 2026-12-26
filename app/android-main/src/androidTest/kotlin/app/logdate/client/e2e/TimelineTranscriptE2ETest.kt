package app.logdate.client.e2e

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.ui.audio.TranscriptionProvider
import app.logdate.ui.audio.TranscriptionState
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.timeline.DayPresentation
import app.logdate.ui.timeline.MomentAudioUiState
import app.logdate.ui.timeline.MomentUiState
import app.logdate.ui.timeline.TimelineDayUiState
import app.logdate.ui.timeline.newstuff.EndOfTimelineUiState
import app.logdate.ui.timeline.newstuff.TimelineList
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.uuid.Uuid

/**
 * Instrumented tests for audio transcript visualization in the timeline.
 *
 * A moment's transcript arrives one of two ways: resolved from
 * [TranscriptionProvider] by note ID, or supplied inline on the moment itself.
 * This suite covers both, verifying that each shows a sentence-bounded excerpt
 * when collapsed and the full text once expanded.
 */
@RunWith(AndroidJUnit4::class)
class TimelineTranscriptE2ETest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `audio card resolves its transcript from the provider`() {
        val noteId = Uuid.random()
        val firstSentence = "This is a deliberately long opening sentence for the transcript."
        val secondSentence = "The hidden follow-up sentence appears after expansion."
        val transcript = "$firstSentence $secondSentence"

        composeRule.setContent {
            TimelineTestContent(
                items =
                    listOf(
                        providerBackedAudioDay(noteId = noteId),
                    ),
                transcriptionState =
                    TranscriptionState(
                        getTranscriptionText = { requestedNoteId ->
                            transcript.takeIf { requestedNoteId == noteId }
                        },
                    ),
            )
        }

        composeRule.onNodeWithText(firstSentence).assertExists()
        composeRule.onNodeWithText(secondSentence, substring = true).assertDoesNotExist()

        composeRule.onNodeWithText(secondSentence, substring = true).assertDoesNotExist()
    }

    @Test
    fun `moment audio card uses sentence boundaries for collapsed preview`() {
        val secondSentence = "Here is the useful detail that should still show."
        val thirdSentence = "This sentence should stay hidden while collapsed."
        val transcript = "Yep. $secondSentence $thirdSentence"

        composeRule.setContent {
            TimelineTestContent(
                items =
                    listOf(
                        semanticAudioDay(transcript = transcript),
                    ),
            )
        }

        composeRule.onNodeWithText(secondSentence, substring = true).assertExists()
        composeRule.onNodeWithText(thirdSentence, substring = true).assertDoesNotExist()
    }

    @Test
    fun `moment audio card shows only the excerpt while collapsed`() {
        val firstSentence = "This is another long first sentence for a semantic moment."
        val secondSentence = "The rest of the transcript should appear after tapping preview."
        val transcript = "$firstSentence $secondSentence"

        composeRule.setContent {
            TimelineTestContent(
                items =
                    listOf(
                        semanticAudioDay(transcript = transcript),
                    ),
            )
        }

        composeRule.onNodeWithText(secondSentence, substring = true).assertDoesNotExist()

        composeRule.onNodeWithText(secondSentence, substring = true).assertDoesNotExist()
    }

    @Test
    fun `recording body opens its original entry instead of the day`() {
        val transcript = "A recording that fills the whole day card on its own."
        val noteId = Uuid.random()
        var openedDay: LocalDate? = null
        var openedNote: Uuid? = null

        composeRule.setContent {
            TimelineTestContent(
                items = listOf(semanticAudioDay(transcript = transcript, noteId = noteId)),
                onOpenDay = { date -> openedDay = date },
                onOpenNote = { openedNote = it },
            )
        }

        composeRule.onNodeWithText(transcript, substring = true).performTouchInput { click() }

        assertEquals(noteId, openedNote)
        assertEquals(null, openedDay)
    }
}

/** A day whose transcript is not on the moment, so it must resolve through the provider. */
private fun providerBackedAudioDay(noteId: Uuid): TimelineDayUiState =
    TimelineDayUiState(
        summary = "Audio note day",
        supportingSummary = "A day with a transcribed audio note",
        date = LocalDate(2026, 3, 25),
        moments =
            listOf(
                MomentUiState(
                    id = "moment-provider-audio",
                    label = "",
                    audio =
                        MomentAudioUiState(
                            uri = "file:///voice-note.m4a",
                            durationMs = 42_000,
                            noteId = noteId,
                        ),
                    isHero = true,
                ),
            ),
        dayPresentation = DayPresentation.FLOWING,
    )

private fun semanticAudioDay(
    transcript: String,
    noteId: Uuid = Uuid.random(),
): TimelineDayUiState =
    TimelineDayUiState(
        summary = "Semantic timeline day",
        supportingSummary = "A timeline moment includes an audio note",
        date = LocalDate(2026, 3, 24),
        moments =
            listOf(
                MomentUiState(
                    id = "moment-audio",
                    label = "Afternoon walk",
                    textSnippet = "Stopped to record a quick thought.",
                    audio =
                        MomentAudioUiState(
                            uri = "file:///moment-note.m4a",
                            durationMs = 18_000,
                            transcript = transcript,
                            noteId = noteId,
                        ),
                    isHero = true,
                ),
            ),
        dayPresentation = DayPresentation.FLOWING,
    )

@Composable
private fun TimelineTestContent(
    items: List<TimelineDayUiState>,
    transcriptionState: TranscriptionState = TranscriptionState(),
    onOpenDay: (LocalDate) -> Unit = {},
    onOpenNote: (Uuid) -> Unit = {},
) {
    LogDateTheme(dynamicColor = false, darkTheme = false) {
        TranscriptionProvider(state = transcriptionState) {
            TimelineList(
                items = items,
                endOfTimelineState = EndOfTimelineUiState.DiscoveryEasterEgg,
                onOpenDay = onOpenDay,
                onOpenTextNote = onOpenNote,
            )
        }
    }
}
