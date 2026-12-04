package app.logdate.feature.core.feedback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidDeviceNameTest {
    @Test
    fun `the maker goes before a model that doesn't name it`() {
        assertEquals("Google Pixel 9", androidDeviceName("Google", "Pixel 9"))
        assertEquals("Samsung SM-S921B", androidDeviceName("samsung", "SM-S921B"))
    }

    @Test
    fun `a model that already names its maker isn't repeated`() {
        assertEquals("OnePlus 9", androidDeviceName("OnePlus", "OnePlus 9"))
        assertEquals("HUAWEI P30", androidDeviceName("HUAWEI", "HUAWEI P30"))
    }

    @Test
    fun `missing values fall back to what is known`() {
        assertEquals("Google", androidDeviceName("Google", " "))
        assertEquals("Pixel 9", androidDeviceName("", "Pixel 9"))
        assertNull(androidDeviceName("", ""))
    }
}
