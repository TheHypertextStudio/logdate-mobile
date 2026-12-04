package app.logdate.util

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import kotlinx.datetime.LocalTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals

/**
 * Checks that times follow the phone's "Use 24-hour format" setting rather than the locale alone.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidClockSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var originalLocale: Locale

    @Before
    fun install() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        AndroidClockSettings.install(context)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `24-hour setting shows 24-hour times in a 12-hour locale`() {
        setTime1224("24")

        assertEquals(HourCycle.TwentyFourHour, systemHourCycle())
        assertEquals("15:30", LocalTime(15, 30).formatClockTime())
    }

    @Test
    fun `12-hour setting shows 12-hour times`() {
        setTime1224("12")

        assertEquals(HourCycle.TwelveHour, systemHourCycle())
        assertEquals("3:30 PM", LocalTime(15, 30).formatClockTime().replace(' ', ' '))
    }

    @Test
    fun `refresh publishes the new setting`() {
        setTime1224("12")
        SystemClockFormat.refresh()
        setTime1224("24")

        SystemClockFormat.refresh()

        assertEquals(HourCycle.TwentyFourHour, SystemClockFormat.hourCycle.value)
    }

    private fun setTime1224(value: String) {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, value)
    }
}
