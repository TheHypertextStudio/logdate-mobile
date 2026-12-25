package app.logdate.client.ui

import android.app.Application
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowInsetsControllerCompat
import app.logdate.ui.platform.ImmersiveSystemBarEffect
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImmersiveSystemBarEffectTest {
    @Test
    fun iconsStayLightUntilTheLastDarkViewLeaves() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val page = FrameLayout(activity)
            activity.setContentView(page)
            val bars = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            bars.isAppearanceLightStatusBars = true
            bars.isAppearanceLightNavigationBars = true

            val camera = page.addDarkView()
            assertFalse(bars.isAppearanceLightStatusBars)
            assertFalse(bars.isAppearanceLightNavigationBars)

            val photo = page.addDarkView()
            camera.disposeComposition()
            assertFalse(bars.isAppearanceLightStatusBars, "The photo that opened over the camera is still dark")
            assertFalse(bars.isAppearanceLightNavigationBars)

            photo.disposeComposition()
            assertTrue(bars.isAppearanceLightStatusBars)
            assertTrue(bars.isAppearanceLightNavigationBars)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun ViewGroup.addDarkView(): ComposeView =
        ComposeView(context).also { view ->
            view.setContent { ImmersiveSystemBarEffect() }
            addView(view)
        }
}
