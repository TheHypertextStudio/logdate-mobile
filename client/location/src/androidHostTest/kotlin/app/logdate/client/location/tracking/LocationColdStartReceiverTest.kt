package app.logdate.client.location.tracking

import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransitionEvent
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.LocationResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import com.google.android.gms.location.ActivityTransition as PlayActivityTransition

class LocationColdStartReceiverTest {
    @BeforeTest
    fun ensureKoinStoppedBefore() {
        if (GlobalContext.getOrNull() != null) stopKoin()
    }

    @AfterTest
    fun ensureKoinStoppedAfter() {
        if (GlobalContext.getOrNull() != null) stopKoin()
    }

    @Test
    fun `OptimizedBackgroundLocationReceiver ignores broadcasts when Koin has not started`() {
        val context = mockk<Context>(relaxed = true)
        val intent = mockk<Intent>(relaxed = true)
        every { intent.action } returns OPTIMIZED_BACKGROUND_LOCATION_UPDATE_ACTION
        val result = mockk<LocationResult>(relaxed = true)

        mockkStatic(LocationResult::class)
        try {
            every { LocationResult.extractResult(intent) } returns result
            OptimizedBackgroundLocationReceiver().onReceive(context, intent)
        } finally {
            unmockkStatic(LocationResult::class)
        }
    }

    @Test
    fun `ActivityTransitionReceiver ignores broadcasts when Koin has not started`() {
        val context = mockk<Context>(relaxed = true)
        val intent = mockk<Intent>(relaxed = true)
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
            ActivityTransitionReceiver().onReceive(context, intent)
        } finally {
            unmockkStatic(ActivityTransitionResult::class)
        }
    }

    @Test
    fun `LocationRecordingActionReceiver ignores broadcasts when Koin has not started`() {
        val context = mockk<Context>(relaxed = true)
        val intent = mockk<Intent>(relaxed = true)
        every { intent.action } returns LocationRecordingActionReceiver.ACTION_PAUSE

        LocationRecordingActionReceiver().onReceive(context, intent)
    }
}
