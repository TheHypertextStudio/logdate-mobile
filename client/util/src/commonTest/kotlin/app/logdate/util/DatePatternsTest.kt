package app.logdate.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatePatternsTest {
    @Test
    fun `twelve hour locale patterns become twenty four hour without the day period`() {
        assertEquals("HH:mm", DatePatterns.withHourCycle("h:mm a", HourCycle.TwentyFourHour))
        assertEquals("HH:mm", DatePatterns.withHourCycle("h:mm\u202Fa", HourCycle.TwentyFourHour))
        assertEquals("HH:mm", DatePatterns.withHourCycle("a h:mm", HourCycle.TwentyFourHour))
        assertEquals("HH:mm", DatePatterns.withHourCycle("aK:mm", HourCycle.TwentyFourHour))
        assertEquals("HH:mm", DatePatterns.withHourCycle("Bh:mm", HourCycle.TwentyFourHour))
    }

    @Test
    fun `twenty four hour locale patterns gain a day period on a twelve hour clock`() {
        assertEquals("h:mm a", DatePatterns.withHourCycle("HH:mm", HourCycle.TwelveHour))
        assertEquals("h 'h' mm a", DatePatterns.withHourCycle("HH 'h' mm", HourCycle.TwelveHour))
        assertEquals("ah:mm", DatePatterns.withHourCycle("H:mm", HourCycle.TwelveHour, language = "ja"))
        assertEquals("ah:mm", DatePatterns.withHourCycle("HH:mm", HourCycle.TwelveHour, language = "zh"))
    }

    @Test
    fun `patterns already on the requested clock are unchanged`() {
        assertEquals("h:mm a", DatePatterns.withHourCycle("h:mm a", HourCycle.TwelveHour))
        assertEquals("HH:mm", DatePatterns.withHourCycle("HH:mm", HourCycle.TwentyFourHour))
        assertEquals("HH 'h' mm", DatePatterns.withHourCycle("HH 'h' mm", HourCycle.TwentyFourHour))
    }

    @Test
    fun `quoted letters are never read as fields`() {
        assertFalse(DatePatterns.usesTwentyFourHour("h 'H' mm a"))
        assertTrue(DatePatterns.usesTwentyFourHour("HH 'h' mm"))
        assertEquals("HH 'o''clock' mm", DatePatterns.withHourCycle("h 'o''clock' mm a", HourCycle.TwentyFourHour))
    }

    @Test
    fun `year and its separators are removed in each locale order`() {
        assertEquals("MMMM d", DatePatterns.withoutYear("MMMM d, y"))
        assertEquals("d. MMMM", DatePatterns.withoutYear("d. MMMM y"))
        assertEquals("d MMMM", DatePatterns.withoutYear("d MMMM y"))
        assertEquals("d 'de' MMMM", DatePatterns.withoutYear("d 'de' MMMM 'de' y"))
        assertEquals("d MMMM", DatePatterns.withoutYear("d MMMM y 'г'."))
        assertEquals("M月d日", DatePatterns.withoutYear("y年M月d日"))
        assertEquals("M월 d일", DatePatterns.withoutYear("y년 M월 d일"))
        assertEquals("MMMM d", DatePatterns.withoutYear("MMMM d"))
    }

    @Test
    fun `day and its separators are removed in each locale order`() {
        assertEquals("LLLL y", DatePatterns.monthAndYear("MMMM d, y"))
        assertEquals("LLLL y", DatePatterns.monthAndYear("d. MMMM y"))
        assertEquals("LLLL 'de' y", DatePatterns.monthAndYear("d 'de' MMMM 'de' y"))
        assertEquals("LLLL y 'г'.", DatePatterns.monthAndYear("d MMMM y 'г'."))
        assertEquals("y年L月", DatePatterns.monthAndYear("y年M月d日"))
        assertEquals("y년 L월", DatePatterns.monthAndYear("y년 M월 d일"))
        assertEquals("y. LLLL", DatePatterns.monthAndYear("y. MMMM d."))
    }
}
