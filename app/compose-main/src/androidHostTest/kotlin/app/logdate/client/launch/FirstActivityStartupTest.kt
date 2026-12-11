package app.logdate.client.launch

import android.app.Activity
import android.os.Bundle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class FirstActivityStartupTest {
    private val application = RuntimeEnvironment.getApplication()

    @Test
    fun `a process with no activity never starts`() {
        var starts = 0
        application.startOnFirstActivity { starts++ }

        assertEquals(0, starts, "A WorkManager, broadcast or backup-agent process must not open the journal")
    }

    @Test
    fun `the first activity starts before its own onCreate runs`() {
        var starts = 0
        var startsSeenByOnCreate = -1
        application.startOnFirstActivity { starts++ }

        StartupProbeActivity.onCreated = { startsSeenByOnCreate = starts }
        try {
            Robolectric.buildActivity(StartupProbeActivity::class.java).create()
        } finally {
            StartupProbeActivity.onCreated = {}
        }

        assertEquals(1, startsSeenByOnCreate, "Startup must already be running when the activity's onCreate runs")
    }

    @Test
    fun `later activities do not start again`() {
        var starts = 0
        application.startOnFirstActivity { starts++ }

        repeat(3) { Robolectric.buildActivity(Activity::class.java).create() }

        assertEquals(1, starts)
    }
}

class StartupProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onCreated()
    }

    companion object {
        var onCreated: () -> Unit = {}
    }
}
