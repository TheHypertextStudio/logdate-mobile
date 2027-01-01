package app.logdate.client.e2e.osintegration

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.work.testing.TestListenableWorkerBuilder
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.feature.widgets.OnThisDayWidgetRefreshWorker
import app.logdate.client.location.settings.LocationTrackingSettingsRepository
import app.logdate.client.media.audio.AudioRecordingManager
import app.logdate.client.media.audio.HeardPitch
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.feature.core.settings.ui.HomeWidgetKind
import app.logdate.feature.core.settings.ui.MemoriesWidgetInstallController
import app.logdate.ui.audio.extraction.AmplitudeExtractor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import java.io.File
import java.util.regex.Pattern
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * Photographs the running app for the website and store pages, with Android's own status bar and
 * gesture bar, so each picture fits the screen of a real Pixel 9 Pro and its camera, or a Pixel Tablet.
 *
 * The journal is made up: a year of stand-in photos and a dog named Milo. Everything on screen is the
 * app opened the way a person opens it. Run with `scripts/marketing-screenshots.sh`, which downloads
 * the photos first.
 */
@RunWith(AndroidJUnit4::class)
class MarketingScreenshotsTest {
    /** A screen that never comes fails by itself and says where it stopped, instead of holding up the rest. */
    @get:Rule val limit: Timeout = Timeout.seconds(SCREEN_LIMIT_S)

    private val device = OsSurfaceCapture.device
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun openHome() {
        OsSurfaceCapture.prepareOnboardedApp()
        OsSurfaceCapture.enableFlags(FeatureFlag.CANVAS_EDITOR, FeatureFlag.PLACES_BETA, FeatureFlag.STICKERS)
        makeItEvening()
        OsSurfaceCapture.shellScript("settings put secure theme_customization_overlay_packages '$WARM_COLORS'")
        if (OsSurfaceCapture.formFactor == "phone") OsSurfaceCapture.shapeScreenLike("pixel_9_pro")
        MarketingJournal.keep()
        OsSurfaceCapture.openMainActivity()
        OsSurfaceCapture.enterDemoMode(clock = CLOCK)
        OsSurfaceCapture.showFullSignal()
    }

    @After fun leave() {
        OsSurfaceCapture.stopRecording()
        OsSurfaceCapture.exitDemoMode()
        OsSurfaceCapture.shell("cmd uimode night no")
        OsSurfaceCapture.shell("am start -n ${OsSurfaceCapture.packageName}/app.logdate.client.MainActivity -f $CLEARED_TASK")
        Thread.sleep(2_000L)
    }

    @Test fun timeline() {
        photograph("timeline")
    }

    @Test fun library() {
        OsSurfaceCapture.waitForText("Library").click()
        photograph("library")
    }

    @Test fun rewind() {
        OsSurfaceCapture.waitForText("Rewind").click()
        OsSurfaceCapture.waitForText("Play Rewind", timeoutMs = REWIND_WAIT_MS)
        photograph("rewind")
        OsSurfaceCapture.waitForText("Play Rewind").click()
        // It waits on its first page, so each page is photographed and then turned.
        repeat(REWIND_PAGES) { page ->
            Thread.sleep(REWIND_PAGE_MS)
            OsSurfaceCapture.capture(SURFACE, "rewind-playing-${page + 1}")
            device.findObject(By.desc("Next memory"))?.click() ?: device.click(device.displayWidth * 9 / 10, device.displayHeight / 2)
        }
    }

    /** The year's carousel, which Rewind offers in December and January. Otherwise one made from today. */
    @Test fun carousel() {
        OsSurfaceCapture.waitForText("Rewind").click()
        val year = device.wait(Until.findObject(By.textStartsWith("Your 20")), REWIND_WAIT_MS)
        if (year != null) {
            year.click()
        } else {
            val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
            open("logdate://day/$today")
            OsSurfaceCapture.waitForText("Make a carousel").click()
        }
        OsSurfaceCapture.waitForText("Share")
        photograph("carousel-editor")
        device.findObject(By.desc("Preview"))?.let {
            it.click()
            photograph("carousel-preview")
        }
    }

    @Test fun audioNote() {
        open("logdate://note/${MarketingJournal.AUDIO_NOTE}")
        val play = OsSurfaceCapture.waitForText("Play")
        photograph("audio-note")
        play.click()
        // The controls leave the screen a few seconds into playback.
        Thread.sleep(PLAYING_MS)
        OsSurfaceCapture.capture(SURFACE, "audio-note-playing")
    }

    /**
     * A recording as it is made. The emulator has no microphone to speak into, so the running
     * recorder is given the loudness, pitch and words of the audio note above.
     */
    @Test fun recording() {
        val koin = GlobalContext.get()
        val recorder = koin.get<AudioRecordingManager>()
        val sound =
            runBlocking {
                koin.get<AmplitudeExtractor>().extractAmplitudes(
                    Uri.fromFile(MarketingJournal.recordedNote()).toString(),
                    HEARD_SAMPLES,
                )
            }
        koin.loadModules(listOf(module { single<AudioRecordingManager> { HearingRecorder(recorder, sound) } }), allowOverride = true)
        try {
            OsSurfaceCapture.openCapture("voice")
            OsSurfaceCapture.waitForText("Finish")
            for ((name, wait) in listOf("recording-started" to STARTED_MS, "recording" to SPEAKING_MS)) {
                Thread.sleep(wait)
                // The clock and the mic chip come from Android, which hides its own icons for the chip.
                OsSurfaceCapture.capture(SURFACE, name)
            }
        } finally {
            koin.loadModules(listOf(module { single<AudioRecordingManager> { recorder } }), allowOverride = true)
        }
    }

    /** A day opened from the timeline, morning first, scrolled once for the rest of it. */
    @Test fun day() {
        open("logdate://day/${Clock.System.todayIn(TimeZone.currentSystemDefault())}")
        photograph("day")
        scrollDown()
        photograph("day-more")
    }

    @Test fun timelineAtNight() {
        OsSurfaceCapture.shell("cmd uimode night yes")
        OsSurfaceCapture.enterDemoMode(clock = "2312")
        OsSurfaceCapture.showFullSignal()
        photograph("timeline-night")
        OsSurfaceCapture.waitForText("Library").click()
        photograph("library-night")
    }

    @Test fun timelineEarlier() {
        repeat(2) { scrollDown() }
        photograph("timeline-earlier")
    }

    @Test fun libraryEarlier() {
        OsSurfaceCapture.waitForText("Library").click()
        photograph("library-this-year")
        repeat(2) { scrollDown() }
        photograph("library-earlier")
    }

    @Test fun journals() {
        OsSurfaceCapture.waitForText("Journals").click()
        photograph("journals")
        val milo =
            runBlocking {
                GlobalContext
                    .get()
                    .get<JournalRepository>()
                    .allJournalsObserved
                    .first()
            }.first {
                it.title ==
                    MarketingJournal.MILO
            }
        OsSurfaceCapture.openJournal(milo.id.toString())
        photograph("journal")
    }

    /** One search that finds a caption and one that finds a spoken word. */
    @Test fun search() {
        for (word in listOf("milo", "majesty")) {
            open("logdate://search")
            val field =
                checkNotNull(device.wait(Until.findObject(By.clazz("android.widget.EditText")), REWIND_WAIT_MS / 3)) { "No search field" }
            field.text = word
            device.waitForIdle()
            // The keyboard covers half the results. Without one, Back would leave the search.
            if ("mInputShown=true" in OsSurfaceCapture.shell("dumpsys input_method")) device.pressBack()
            photograph("search-$word")
        }
    }

    @Test fun places() {
        // Places says so when it is not keeping new visits, and this journal's owner does keep them.
        val accesses = listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "ACTIVITY_RECOGNITION")
        for (access in accesses) {
            OsSurfaceCapture.shell("pm grant ${OsSurfaceCapture.packageName} android.permission.$access")
        }
        // The phone is standing in the middle of the day's visits, not where emulators start.
        OsSurfaceCapture.shell("cmd location set-location-enabled true")
        OsSurfaceCapture.shell("appops set com.android.shell android:mock_location allow")
        for (provider in listOf("gps", "network", "fused")) {
            OsSurfaceCapture.shell("cmd location providers add-test-provider $provider")
            OsSurfaceCapture.shell("cmd location providers set-test-provider-enabled $provider true")
            OsSurfaceCapture.shell("cmd location providers set-test-provider-location $provider --location $PARK")
        }
        runBlocking {
            val settings = GlobalContext.get().get<LocationTrackingSettingsRepository>()
            settings.updateSettings(settings.getSettings().copy(backgroundTrackingEnabled = true))
        }
        // From Home, so the picture has the search bar and the navigation around the map.
        OsSurfaceCapture.waitForText("Places").click()
        // Map tiles come from the network and keep arriving after the screen first holds still.
        Thread.sleep(MAP_MS)
        device.wait(Until.gone(By.text("Map is taking longer to load")), REWIND_WAIT_MS)
        Thread.sleep(MAP_MS)
        photograph("places")
        device.findObject(By.desc(Pattern.compile("(?i).*expand.*")))?.click()
        photograph("places-list")
    }

    /** A photo shared into LogDate from another app, with words being written about it. */
    @Test fun writing() {
        sharePhoto("milo-blanket")
        photograph("editor-photo")
        OsSurfaceCapture.openCapture("text")
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), REWIND_WAIT_MS / 3)
        field?.click()
        field?.text = "Milo would not come out of the blanket, so the blanket came on the walk."
        photograph("editor-writing")
    }

    /** One photo opened from the Library, then cut out of its background. */
    @Test fun sticker() {
        val sent = GlobalContext.get().get<JournalNotesRepository>()
        val photo =
            runBlocking { sent.allNotesObserved.first() }.first {
                (it as? JournalNote.Image)?.caption ==
                    "Good morning, your majesty"
            }
        open("logdate://note/${photo.uid}")
        photograph("photo")
        val make =
            device.findObject(By.desc("Make a sticker")) ?: device.findObject(By.text("Make a sticker")) ?: openMenuFor("Make a sticker")
        make.click()
        // The first sticker on a phone waits for Google Play services to fetch what finds the subject.
        Thread.sleep(STILL_MS)
        device.wait(Until.gone(By.text(Pattern.compile("(Opening|Finding|Getting|Downloading|Cutting).*"))), STICKER_MS)
        photograph("sticker")
    }

    @Test fun homeScreenWidget() {
        useWarmWallpaper()
        val widgets = GlobalContext.get().get<MemoriesWidgetInstallController>()
        for (kind in listOf(HomeWidgetKind.NEW_ENTRY, HomeWidgetKind.RECALL)) {
            runBlocking { widgets.requestAddToHomeScreen(kind) }
            val add = device.wait(Until.findObject(By.text(Pattern.compile("(?i)add( to home screen| automatically)"))), ADD_WIDGET_MS)
            checkNotNull(add) { "The launcher did not offer to add the $kind widget" }.click()
            Thread.sleep(ADD_WIDGET_MS / 4)
        }
        // The Memories widget asks what to show first, on a screen Android keeps out of pictures.
        val done = device.wait(Until.findObject(By.text("Done")), REWIND_WAIT_MS)
        checkNotNull(done) { "The Memories widget did not open its setup" }.click()
        device.wait(Until.gone(By.text("Done")), ADD_WIDGET_MS)
        // The widgets fill themselves in from background work, which a busy emulator puts off.
        runBlocking { TestListenableWorkerBuilder<OnThisDayWidgetRefreshWorker>(context).build().doWork() }
        Thread.sleep(ADD_WIDGET_MS * 3)
        device.pressHome()
        photograph("home-screen")
        // The launcher puts new widgets on the page after the one it opens on.
        val (width, middle) = device.displayWidth to device.displayHeight / 2
        device.swipe(width * 4 / 5, middle, width / 5, middle, HOME_PAGE_STEPS)
        photograph("home-screen-widgets")
    }

    /** The evening reminder in the notification shade, with its two answers. */
    @Test fun reminder() {
        OsSurfaceCapture.postEveningCaptureReminder()
        OsSurfaceCapture.openNotifications()
        photograph("reminder")
        OsSurfaceCapture.collapseShade()
    }

    /**
     * Moves the phone to a time zone where it is now about ten at night, so the whole made-up day has
     * already happened. The status bar still shows whatever time a picture asks for.
     */
    private fun makeItEvening() {
        val utcHour =
            Clock.System
                .now()
                .toLocalDateTime(TimeZone.UTC)
                .hour
        val ahead = Math.floorMod(EVENING_HOUR - utcHour + WEST, HOURS) - WEST
        // POSIX names count the other way: Etc/GMT-3 is three hours ahead.
        val zone = if (ahead > 0) "Etc/GMT-$ahead" else "Etc/GMT+${-ahead}"
        if (TimeZone.currentSystemDefault().id == zone) return
        val said = OsSurfaceCapture.shell("cmd alarm set-timezone $zone")
        val deadline = System.currentTimeMillis() + ZONE_WAIT_MS
        while (TimeZone.currentSystemDefault().id != zone && System.currentTimeMillis() < deadline) Thread.sleep(STILL_MS)
        val now = OsSurfaceCapture.shell("date")
        OsSurfaceCapture.writeEvidence(SURFACE, "time-zone", "$zone\n$said\n$now\n${TimeZone.currentSystemDefault()}")
    }

    /** The phone's own wallpaper is pale at the top, where the launcher still draws a white clock. */
    private fun useWarmWallpaper() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.adoptShellPermissionIdentity("android.permission.SET_WALLPAPER")
        try {
            MarketingJournal.photo("leaves").inputStream().use { WallpaperManager.getInstance(context).setStream(it) }
        } finally {
            automation.dropShellPermissionIdentity()
        }
    }

    private fun sharePhoto(name: String) {
        val file = MarketingJournal.photo(name).copyTo(File(context.cacheDir, "$name.jpg"), overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${OsSurfaceCapture.packageName}.provider", file)
        context.startActivity(
            Intent(Intent.ACTION_SEND)
                .setType("image/jpeg")
                .setPackage(OsSurfaceCapture.packageName)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
        device.waitForIdle()
    }

    private fun openMenuFor(action: String) =
        device.findObject(By.desc(Pattern.compile("(?i)more.*")))?.click().let { OsSurfaceCapture.waitForText(action) }

    private fun scrollDown() {
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, SCROLL_STEPS)
        device.waitForIdle()
    }

    private fun open(link: String) {
        OsSurfaceCapture.shell("am start -a android.intent.action.VIEW -d $link -f 0x10000000 ${OsSurfaceCapture.packageName}")
        device.waitForIdle()
    }

    /** Saves the screen once it has stopped changing, which is when its photos have loaded. */
    private fun photograph(name: String) {
        val shot = File(context.cacheDir, "still.png")
        var before = ByteArray(0)
        for (check in 1..STILL_CHECKS) {
            Thread.sleep(STILL_MS)
            device.takeScreenshot(shot)
            val now = shot.readBytes()
            if (check > 2 && now.contentEquals(before)) break
            before = now
        }
        OsSurfaceCapture.capture(SURFACE, name)
    }

    private companion object {
        const val SURFACE = "marketing"
        const val SCREEN_LIMIT_S = 300L

        /** The time Android's own product pictures show. */
        const val CLOCK = "0930"
        const val CLEARED_TASK = "0x10008000"

        /** Material You colors for someone whose wallpaper is warm, close to logdate.app's clay. */
        const val WARM_COLORS =
            """{"android.theme.customization.system_palette":"A85F4E","android.theme.customization.accent_color":"A85F4E",""" +
                """"android.theme.customization.color_source":"preset","android.theme.customization.theme_style":"TONAL_SPOT"}"""
        const val EVENING_HOUR = 22
        const val WEST = 11
        const val HOURS = 24
        const val ZONE_WAIT_MS = 10_000L
        const val MAP_MS = 12_000L

        /** The made-up journal's park, as `cmd location` reads it. */
        const val PARK = "45.5212,-122.6263"
        const val STICKER_MS = 150_000L
        const val ADD_WIDGET_MS = 12_000L
        const val SCROLL_STEPS = 40
        const val HOME_PAGE_STEPS = 12
        const val STILL_CHECKS = 12
        const val STILL_MS = 800L
        const val REWIND_WAIT_MS = 90_000L
        const val REWIND_PAGES = 7
        const val REWIND_PAGE_MS = 2_500L
        const val PLAYING_MS = 1_800L
        const val STARTED_MS = 4_000L
        const val SPEAKING_MS = 20_000L

        /** Ten a second, as often as the recorder reports its level. */
        const val HEARD_SAMPLES = 385
    }

    /** The app's [recorder], hearing [sound] and [MarketingJournal.SPOKEN] instead of a silent microphone. */
    private class HearingRecorder(
        private val recorder: AudioRecordingManager,
        private val sound: List<SoundSample>,
    ) : AudioRecordingManager by recorder {
        override var currentPitch: HeardPitch? = null
            private set

        override fun getAudioLevelFlow(): Flow<Float> =
            flow {
                var next = 0
                while (true) {
                    val sample = sound[next++ % sound.size]
                    currentPitch = HeardPitch(semitones = MIDDLE_OF_A_VOICE + sample.lift * VOICE_RANGE, isVoice = true)
                    emit(sample.level)
                    delay(HEARD_EVERY_MS)
                }
            }

        override fun getTranscriptionFlow(): Flow<String?> = flow { emit(null) }

        override fun getStructuredTranscriptionFlow(): Flow<TranscriptionResult> =
            flow {
                val words = MarketingJournal.SPOKEN.split(' ')
                delay(FIRST_WORD_MS)
                for (count in 1..words.size) {
                    emit(TranscriptionResult.Success(words.take(count).joinToString(" ")))
                    delay(WORD_MS)
                }
            }

        private companion object {
            const val MIDDLE_OF_A_VOICE = 9f
            const val VOICE_RANGE = 7f
            const val HEARD_EVERY_MS = 100L
            const val FIRST_WORD_MS = 6_000L
            const val WORD_MS = 420L
        }
    }
}
