package app.logdate.client.e2e

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.client.MainActivity
import app.logdate.client.device.restore.PostRestoreDetector
import app.logdate.client.domain.rewind.GenerateBasicRewindResult
import app.logdate.client.domain.rewind.GenerateBasicRewindUseCase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.util.getLocaleFirstDayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Fills a test device with weeks of made-up memories and their Rewinds, so the Rewind tab,
 * Timeline and Library show real content on a phone that must never hold a real journal.
 *
 * Every note is invented and starts with [SEED_MARKER], and a second run adds nothing. It runs
 * only when asked, so ordinary device runs skip it:
 *
 * ```
 * adb shell am instrument -w -e seedSyntheticLibrary true \
 *   -e class app.logdate.client.e2e.SyntheticLibrarySeeder \
 *   studio.hypertext.logdate.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * Instrumenting with `am instrument` keeps the app's data; `connectedAndroidTest` would
 * uninstall it afterwards.
 */
@RunWith(AndroidJUnit4::class)
class SyntheticLibrarySeeder {
    @Test
    fun seedWeeksOfMemoriesAndTheirRewinds() =
        runBlocking {
            assumeTrue(
                "Runs only with -e seedSyntheticLibrary true",
                InstrumentationRegistry.getArguments().getString(SEED_ARGUMENT) == "true",
            )
            openOnceLikeAFirstLaunch()
            val koin = GlobalContext.get()
            val notes = koin.get<JournalNotesRepository>()
            val generateRewind = koin.get<GenerateBasicRewindUseCase>()
            val existing = notes.allNotesObserved.first()
            assumeTrue(
                "This device already holds the synthetic library",
                existing.none { it is JournalNote.Text && it.content.startsWith(SEED_MARKER) },
            )

            val timeZone = TimeZone.currentSystemDefault()
            val weekStart = getLocaleFirstDayOfWeek()
            val today = Clock.System.todayIn(timeZone)
            val thisWeek = today.minus((today.dayOfWeek.ordinal - weekStart.ordinal + DAYS_IN_WEEK) % DAYS_IN_WEEK, DateTimeUnit.DAY)
            val weeks = (0 until WEEKS).map { ago -> thisWeek.minus(ago * DAYS_IN_WEEK, DateTimeUnit.DAY) }

            weeks.forEachIndexed { weekIndex, start ->
                MEMORIES.shuffled(kotlin.random.Random(weekIndex)).take(NOTES_PER_WEEK).forEachIndexed { day, text ->
                    val date = start.plus(day, DateTimeUnit.DAY).takeIf { it <= today } ?: return@forEachIndexed
                    val at = date.atStartOfDayIn(timeZone) + MORNING + (day * 97).minutes
                    notes.create(JournalNote.Text(creationTimestamp = at, lastUpdated = at, content = "$SEED_MARKER$text"))
                }
            }

            // The current week builds its own Rewind as it goes; finished weeks need one each.
            val generated =
                weeks.drop(1).count { start ->
                    val result =
                        generateRewind(
                            startTime = start.atStartOfDayIn(timeZone),
                            endTime = start.plus(DAYS_IN_WEEK, DateTimeUnit.DAY).atStartOfDayIn(timeZone),
                        )
                    result is GenerateBasicRewindResult.Success
                }
            assertTrue(generated > 0, "No Rewind was generated for the seeded weeks")
        }

    /**
     * A first launch marks the phone as set up. Without that mark, LogDate reads a journal it never
     * saw being written as an unfinished Android transfer and refuses to open it, so the seed has to
     * arrive after the mark, as a person's first notes would.
     */
    private fun openOnceLikeAFirstLaunch() {
        val detector = PostRestoreDetector(InstrumentationRegistry.getInstrumentation().targetContext)
        if (!detector.shouldValidatePrivacyMetadata()) return
        ActivityScenario.launch(MainActivity::class.java).use {
            val deadline = SystemClock.uptimeMillis() + FIRST_LAUNCH_TIMEOUT_MS
            while (detector.shouldValidatePrivacyMetadata()) {
                check(SystemClock.uptimeMillis() < deadline) { "LogDate's first launch never marked this phone as set up" }
                SystemClock.sleep(POLL_MS)
            }
        }
    }

    private companion object {
        const val FIRST_LAUNCH_TIMEOUT_MS = 30_000L
        const val POLL_MS = 200L
        const val SEED_ARGUMENT = "seedSyntheticLibrary"

        /** Marks every invented note, so a later run can tell the device was already seeded. */
        const val SEED_MARKER = "\u200B"
        const val WEEKS = 8
        const val NOTES_PER_WEEK = 6
        const val DAYS_IN_WEEK = 7
        val MORNING = 8.hours

        val MEMORIES =
            listOf(
                "Took the long way home and stopped by the park. The light through the trees was worth it.",
                "Made soup for the first time this season. Too much pepper, still good.",
                "Called Grandma. She told the story about the lake house again and I didn't mind.",
                "Finished the book on the bus and sat there a minute before getting off.",
                "Farmers market: peaches are done, apples are in. Bought too many anyway.",
                "Rained all afternoon. Cleaned the desk and found the concert ticket from June.",
                "Ran the river loop without stopping for the first time.",
                "Dinner with Sam and Priya. We stayed until they stacked the chairs.",
                "Quiet day. Wrote three pages and deleted two.",
                "Fixed the squeaky door. Small win, big relief.",
                "Saw a heron at the pond again. Same spot as last week.",
                "Tried the new bakery on Fifth. The cardamom bun is the one.",
                "Long call with an old friend. We picked up like no time had passed.",
                "Planted the bulbs before the frost. See you in spring.",
            )
    }
}
