package app.logdate.feature.core.main

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class QuietSaveReturnTest {
    @Test
    fun `a visit that ends while the message is showing leaves it for the next visit`() =
        runTest {
            val host = SnackbarHostState()
            var consumed = 0
            val visit = launch { showQuietSaveReturn(host, "Saved", "Open draft") { consumed++ } }
            runCurrent()
            assertNotNull(host.currentSnackbarData)
            assertEquals(0, consumed)
            visit.cancel()
            runCurrent()
            assertNull(host.currentSnackbarData)
            assertEquals(0, consumed)

            val nextVisit = launch { showQuietSaveReturn(host, "Saved", "Open draft") { consumed++ } }
            runCurrent()
            assertEquals("Saved", host.currentSnackbarData?.visuals?.message)
            nextVisit.cancel()
        }

    @Test
    fun `dismissing the message acknowledges it once`() =
        runTest {
            val host = SnackbarHostState()
            var consumed = 0
            var result: SnackbarResult? = null
            launch { result = showQuietSaveReturn(host, "Saved", "Open draft") { consumed++ } }
            runCurrent()
            host.currentSnackbarData!!.dismiss()
            runCurrent()
            assertEquals(SnackbarResult.Dismissed, result)
            assertEquals(1, consumed)
        }

    @Test
    fun `opening the draft from the message acknowledges it once`() =
        runTest {
            val host = SnackbarHostState()
            var consumed = 0
            var result: SnackbarResult? = null
            launch { result = showQuietSaveReturn(host, "Saved", "Open draft") { consumed++ } }
            runCurrent()
            host.currentSnackbarData!!.performAction()
            runCurrent()
            assertEquals(SnackbarResult.ActionPerformed, result)
            assertEquals(1, consumed)
        }

    @Test
    fun `a queued message is not consumed before presentation`() =
        runTest {
            val host = SnackbarHostState()
            val other = launch { host.showSnackbar("Another message") }
            runCurrent()
            var consumed = 0
            val queued = launch { showQuietSaveReturn(host, "Saved", "Open draft") { consumed++ } }
            runCurrent()
            assertEquals(0, consumed)
            queued.cancel()
            other.cancel()
        }
}
