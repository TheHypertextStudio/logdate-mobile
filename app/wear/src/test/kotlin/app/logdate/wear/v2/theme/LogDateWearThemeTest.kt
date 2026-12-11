package app.logdate.wear.v2.theme

import android.content.Context
import io.mockk.mockk
import org.junit.Test
import kotlin.test.assertSame

class LogDateWearThemeTest {
    @Test
    fun `turning dynamic color off gives Material's baseline colors`() {
        assertSame(BaselineColorScheme, colorSchemeFor(mockk<Context>(), dynamicColor = false))
    }
}
