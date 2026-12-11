package app.logdate.wear.v2.phone

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SharedPhoneLinkTest {
    private var lookups = 0
    private val phone =
        flow {
            lookups++
            emit(PhoneLink.Connected(nodeId = "phone-1", phoneName = "Pixel"))
            awaitCancellation()
        }

    @Test
    fun `prewarming looks up the phone before the first run asks`() =
        runTest {
            val shared = SharedPhoneLink(phone, backgroundScope)
            shared.prewarm()
            runCurrent()

            assertEquals(1, lookups)
            assertEquals(PhoneLink.Connected("phone-1", "Pixel"), shared.state.value)
            assertEquals(PhoneLink.Connected("phone-1", "Pixel"), shared.state.filterNotNull().first())
            assertEquals(1, lookups)
        }

    @Test
    fun `an old answer is dropped once nobody reads it`() =
        runTest {
            val shared = SharedPhoneLink(phone, backgroundScope)
            shared.prewarm()
            runCurrent()

            advanceTimeBy((SharedPhoneLink.PREWARM + SharedPhoneLink.KEEP_WARM).inWholeMilliseconds + 1)
            runCurrent()

            assertNull(shared.state.value)
        }
}
