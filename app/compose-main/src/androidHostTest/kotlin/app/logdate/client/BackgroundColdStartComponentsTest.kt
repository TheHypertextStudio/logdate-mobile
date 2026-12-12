package app.logdate.client

import android.content.Intent
import androidx.work.WorkerParameters
import app.logdate.client.activity.PhoneActivityTransitionReceiver
import app.logdate.client.ambient.ACTION_QUICK_REPLY
import app.logdate.client.ambient.EXTRA_QUICK_REPLY_NOTIFICATION_ID
import app.logdate.client.ambient.EXTRA_QUICK_REPLY_TEXT
import app.logdate.client.ambient.QuickReplyReceiver
import app.logdate.client.bubble.FloatRecorderReceiver
import app.logdate.client.location.tracking.ActivityAwareLocationService
import app.logdate.client.notifications.ACTION_FLOAT_RECORDER
import app.logdate.di.StartedKoinWorkerFactory
import com.google.android.gms.location.ActivityTransitionEvent
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.google.android.gms.location.ActivityTransition as PlayActivityTransition

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class BackgroundColdStartComponentsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun ensureKoinStoppedBefore() {
        if (GlobalContext.getOrNull() != null) stopKoin()
    }

    @After
    fun ensureKoinStoppedAfter() {
        if (GlobalContext.getOrNull() != null) stopKoin()
    }

    @Test
    fun `PhoneActivityTransitionReceiver ignores broadcasts before Koin starts`() {
        val intent = Intent()
        val result = mockk<ActivityTransitionResult>(relaxed = true)
        every { result.transitionEvents } returns
            listOf(
                ActivityTransitionEvent(
                    DetectedActivity.WALKING,
                    PlayActivityTransition.ACTIVITY_TRANSITION_ENTER,
                    1_000L,
                ),
            )

        mockkStatic(ActivityTransitionResult::class)
        try {
            every { ActivityTransitionResult.hasResult(intent) } returns true
            every { ActivityTransitionResult.extractResult(intent) } returns result
            PhoneActivityTransitionReceiver().onReceive(context, intent)
        } finally {
            unmockkStatic(ActivityTransitionResult::class)
        }
    }

    @Test
    fun `QuickReplyReceiver ignores broadcasts before Koin starts`() {
        val intent =
            Intent(ACTION_QUICK_REPLY).apply {
                putExtra(EXTRA_QUICK_REPLY_NOTIFICATION_ID, 42)
                putExtra(EXTRA_QUICK_REPLY_TEXT, "Quiet note")
            }
        QuickReplyReceiver().onReceive(context, intent)
    }

    @Test
    fun `FloatRecorderReceiver ignores broadcasts before Koin starts`() {
        FloatRecorderReceiver().onReceive(context, Intent(ACTION_FLOAT_RECORDER))
    }

    @Test
    fun `StartedKoinWorkerFactory returns null on main thread when Koin has not started`() {
        val params = mockk<WorkerParameters>(relaxed = true)
        val worker =
            StartedKoinWorkerFactory().createWorker(
                context,
                "app.logdate.client.shortcuts.DynamicShortcutRefreshWorker",
                params,
            )
        assertNull(worker)
    }

    @Test
    fun `ActivityAwareLocationService starts and destroys cleanly before Koin starts`() {
        val controller = Robolectric.buildService(ActivityAwareLocationService::class.java)
        val service = controller.create().startCommand(0, 0).get()
        assertTrue(shadowOf(service).isStoppedBySelf)
        controller.destroy()
        assertNull(ActivityAwareLocationService.instance)
    }

    @Test
    fun `LogDateApplication newImageLoader succeeds before Koin starts`() {
        val loader = LogDateApplication().newImageLoader(context)
        assertNotNull(loader)
    }
}
