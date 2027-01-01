package app.logdate.client.e2e.osintegration

import android.content.Context
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.client.domain.location.history.LocationHistoryService
import app.logdate.client.domain.notes.AddNoteUseCase
import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.shared.model.Journal
import app.logdate.shared.model.location.SemanticPlace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn
import org.koin.core.context.GlobalContext
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The made-up journal in the website's pictures: a full day today, a full week before this one, and
 * a memory or more in every month of the past year, kept by someone who lives with a dog named Milo.
 */
internal object MarketingJournal {
    val AUDIO_NOTE = Uuid.parse("00000000-0000-0000-0000-00000000a0d1")
    private const val AUDIO_NOTE_MS = 38_528L

    /** What the audio note says. */
    const val SPOKEN =
        "So Milo would not come out of the blanket this morning. I tried, I really did. I ended up carrying the " +
            "whole thing outside with him still in it. He sat in the leaves like a tiny king, and this lady walked past " +
            "and said, good morning, your majesty! And he just looked at her."

    const val MILO = "Life with Milo"
    private const val WEEKENDS = "Weekends"
    private const val KITCHEN = "Things I cooked"
    private const val FRIENDS = "Us"

    private val zone: TimeZone
        get() = TimeZone.currentSystemDefault()

    /** Saves the whole journal the first time it is asked for. Tests in one run share it. */
    fun keep() {
        val koin = GlobalContext.get()
        val kept = runBlocking { koin.get<JournalNotesRepository>().allNotesObserved.first() }
        if (kept.any { it.uid == AUDIO_NOTE }) return
        val add = koin.get<AddNoteUseCase>()
        val contents = koin.get<JournalContentRepository>()
        val journals = JOURNALS.associateWith { (title, cover) -> createJournal(title, cover) }.mapKeys { it.key.first }
        runBlocking {
            for ((note, journal) in PHOTOS.map { it.note() to it.journal } + WORDS.map { it.note() to it.journal } + (spoken() to MILO)) {
                add(notes = listOf(note), captureCurrentLocation = false)
                journals[journal]?.let { contents.addContentToJournal(note.uid, it) }
            }
            // Saved with its words, or the timeline would say it is still transcribing.
            koin.get<TranscriptionRepository>().updateTranscription(AUDIO_NOTE, SPOKEN, TranscriptionStatus.COMPLETED)
            for ((place, from, to) in VISITS) koin.get<LocationHistoryService>().addVisit(at(0, from), at(0, to), place)
        }
    }

    fun recordedNote(): File = asset("milo-audio-note.m4a")

    fun photo(name: String): File = asset("$name.jpg")

    private fun createJournal(
        title: String,
        cover: String,
    ): Uuid =
        runBlocking {
            val journals = GlobalContext.get().get<JournalRepository>()
            journals.create(Journal(title = title, coverImageUri = photo(cover).uri(), created = at(300, "09:00")))
        }

    private fun spoken(): JournalNote.Audio {
        val at = at(0, "08:55")
        return JournalNote.Audio(
            mediaRef = recordedNote().uri(),
            durationMs = AUDIO_NOTE_MS,
            uid = AUDIO_NOTE,
            creationTimestamp = at,
            lastUpdated = at,
            timeZoneId = zone.id,
            transcription = SPOKEN,
        )
    }

    private fun at(
        daysAgo: Int,
        time: String,
    ): Instant =
        Clock.System
            .todayIn(zone)
            .minus(daysAgo, DateTimeUnit.DAY)
            .atTime(LocalTime.parse(time))
            .toInstant(zone)

    private fun asset(name: String): File {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context: Context = instrumentation.targetContext
        val file = File(context.filesDir, "marketing-$name")
        if (!file.exists()) {
            instrumentation.context.assets
                .open("marketing/$name")
                .use { input -> file.outputStream().use(input::copyTo) }
        }
        return file
    }

    fun File.uri(): String = Uri.fromFile(this).toString()

    private data class Photo(
        val name: String,
        val daysAgo: Int,
        val time: String,
        val caption: String = "",
        val journal: String? = null,
    ) {
        fun note(): JournalNote.Image =
            at(daysAgo, time).let {
                JournalNote.Image(
                    creationTimestamp = it,
                    lastUpdated = it,
                    mediaRef = photo(name).uri(),
                    caption = caption,
                    timeZoneId = zone.id,
                )
            }
    }

    private data class Words(
        val daysAgo: Int,
        val time: String,
        val text: String,
        val journal: String? = null,
    ) {
        fun note(): JournalNote.Text =
            at(daysAgo, time).let {
                JournalNote.Text(creationTimestamp = it, lastUpdated = it, content = text, timeZoneId = zone.id)
            }
    }

    private val JOURNALS =
        listOf(MILO to "milo-blanket", WEEKENDS to "canoe", KITCHEN to "cookies", FRIENDS to "bench")

    private val WORDS =
        listOf(
            Words(0, "12:40", "The bakery saved me the last cardamom bun. I didn't even ask."),
            Words(0, "18:10", "Milo met a bigger dog and hid behind a smaller dog.", MILO),
            Words(1, "22:30", "Dinner ran long and nobody minded."),
            Words(6, "21:15", "Dad played the piano after dinner. He still remembers all of it.", FRIENDS),
            Words(8, "16:20", "Found the good mittens in last year's coat."),
            Words(120, "19:45", "We got lost, shared one granola bar, and saw a fox.", WEEKENDS),
        )

    private val PHOTOS =
        listOf(
            Photo("milo-bed", 0, "07:12", "He is not getting up.", MILO),
            Photo("latte", 0, "08:05", "Keeping this cup"),
            Photo("milo-blanket", 0, "09:10", "Good morning, your majesty", MILO),
            Photo("lights", 0, "20:20", "They finally put the lights up"),
            Photo("sparkler", 1, "23:58", "Mia's last one of the box", FRIENDS),
            Photo("cookies", 1, "15:30", "Second batch. First one is gone.", KITCHEN),
            Photo("raspberries", 2, "09:20", journal = KITCHEN),
            Photo("rain-window", 3, "17:05", "Stayed on the bus one extra stop"),
            Photo("snow-path", 5, "11:30", "First tracks", WEEKENDS),
            Photo("piano", 6, "20:50", journal = FRIENDS),
            Photo("reunion", 7, "14:10", "She's home!", FRIENDS),
            Photo("mittens", 8, "16:25"),
            Photo("honey", 8, "08:40", "From the neighbor's bees", KITCHEN),
            Photo("bar", 9, "21:40", "Trivia night. We were not close.", FRIENDS),
            Photo("bed-book", 10, "10:15", "Nobody needed me until noon"),
            Photo("candy", 11, "19:00", "Grandma's bowl"),
            Photo("bridge", 17, "13:00", journal = WEEKENDS),
            Photo("camera", 24, "15:00", "It still works"),
            Photo("umbrella", 31, "18:45"),
            Photo("fog-forest", 48, "08:10", journal = WEEKENDS),
            Photo("leaves", 64, "16:00"),
            Photo("autumn-path", 78, "15:20", "Milo ate a leaf", MILO),
            Photo("grapes", 92, "12:30", journal = KITCHEN),
            Photo("bike", 105, "18:00", "She let me ride behind", FRIENDS),
            Photo("concert", 120, "22:10", "Couldn't see a thing. Best show of my life."),
            Photo("bus", 140, "10:00", "Theo bought a van", FRIENDS),
            Photo("picnic", 156, "13:40", "Nine mangoes for two people", FRIENDS),
            Photo("canoe", 170, "09:30", "Nobody fell in", WEEKENDS),
            Photo("bench", 185, "19:50", journal = FRIENDS),
            Photo("strawberries", 200, "11:10", journal = KITCHEN),
            Photo("ferris-wheel", 215, "17:30"),
            Photo("lake-canoe", 232, "07:45", journal = WEEKENDS),
            Photo("dandelion", 247, "16:15"),
            Photo("petunias", 262, "12:00"),
            Photo("rainbow", 280, "18:20", "Ran outside in socks for this"),
            Photo("puppy", 300, "15:00", "Met her at the market"),
            Photo("tea", 318, "09:00"),
            Photo("snow-road", 365, "10:30", "First walk of the year", WEEKENDS),
            Photo("golden-field", 730, "17:10", "Two years ago she said yes to the dog", MILO),
        )

    private val HOME = SemanticPlace("marketing-home", "Home", 45.5231, -122.6371, userConfirmed = true)
    private val PARK = SemanticPlace("marketing-park", "Laurelhurst Park", 45.5212, -122.6263, userConfirmed = true)
    private val BAKERY = SemanticPlace("marketing-bakery", "The good bakery", 45.5266, -122.6189, userConfirmed = true)
    private val FRIEND = SemanticPlace("marketing-friend", "Mia's place", 45.5118, -122.6302, userConfirmed = true)
    private val VISITS =
        listOf(
            Triple(HOME, "06:00", "08:40"),
            Triple(PARK, "08:50", "09:40"),
            Triple(BAKERY, "12:15", "12:55"),
            Triple(FRIEND, "18:30", "20:40"),
        )
}
