package app.logdate.feature.core.settings.ui.watch

import app.logdate.feature.core.settings.ui.watch.v2.SetupStepProgress
import app.logdate.feature.core.settings.ui.watch.v2.WatchSetupProgressContext
import app.logdate.feature.core.settings.ui.watch.v2.WatchSetupVisualStep
import app.logdate.feature.core.settings.ui.watch.v2.resolveWatchSetupProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchSetupProgressTest {
    @Test
    fun `non-progress and prerequisite states return null`() {
        for (step in listOf(
            WatchSetupVisualStep.LOADING,
            WatchSetupVisualStep.UNSUPPORTED,
            WatchSetupVisualStep.NO_WATCH,
            WatchSetupVisualStep.DISCOVERY_UNAVAILABLE,
        )) {
            assertNull(resolveWatchSetupProgress(step, WatchStatus.NoWatch))
        }
        assertNull(resolveWatchSetupProgress(WatchSetupVisualStep.REQUEST_FAILED, WatchStatus.NoWatch))
        assertNull(
            resolveWatchSetupProgress(
                WatchSetupVisualStep.REQUEST_FAILED,
                WatchStatus.Unknown(watchName = null, nodeId = null),
            ),
        )
    }

    @Test
    fun `bluetooth off has no progress because it comes before the first step`() {
        assertNull(resolveWatchSetupProgress(WatchSetupVisualStep.BLUETOOTH_OFF, WatchStatus.BluetoothOff))
    }

    @Test
    fun `every install journey starts on Find your watch and advances strictly through 5 steps`() {
        val single = WatchStatus.NotInstalled("Pixel Watch 4", "watch-a")
        val multiple =
            WatchStatus.NotInstalled(
                "Pixel Watch 4",
                "watch-a",
                availableWatches =
                    listOf(
                        DiscoveredWatch("watch-a", "Pixel Watch 4", isNearby = true, appInstalled = false),
                        DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = true),
                    ),
            )
        for (status in listOf(single, multiple)) {
            val expected =
                listOf(
                    WatchSetupVisualStep.FIND_WATCH to SetupStepProgress(1, 5),
                    WatchSetupVisualStep.NOT_INSTALLED to SetupStepProgress(2, 5),
                    WatchSetupVisualStep.INSTALL_SENT to SetupStepProgress(3, 5),
                    WatchSetupVisualStep.LINKING to SetupStepProgress(4, 5),
                    WatchSetupVisualStep.COMPLETE to SetupStepProgress(5, 5),
                )
            var previous = 0f
            expected.forEach { (step, progress) ->
                val resolved = resolveWatchSetupProgress(step, status, WatchSetupProgressContext(sawAppStep = true))
                assertEquals(progress, resolved)
                assertTrue(resolved!!.fraction > previous, "Expected $resolved to advance past $previous")
                previous = resolved.fraction
            }
        }
    }

    @Test
    fun `pairing without app step advances monotonically after Find your watch`() {
        val status = WatchStatus.SettingUp(WatchSetupStep.PairWithPhone("Pixel Watch 4"), "watch-a")
        val paired = WatchSetupProgressContext(sawPairing = true, sawAppStep = false)
        val find = resolveWatchSetupProgress(WatchSetupVisualStep.FIND_WATCH, status)
        val pair = resolveWatchSetupProgress(WatchSetupVisualStep.PAIR_PHONE, status)
        val confirm = resolveWatchSetupProgress(WatchSetupVisualStep.CONFIRM_PHONE, status)
        val linking = resolveWatchSetupProgress(WatchSetupVisualStep.LINKING, status, paired)
        val complete = resolveWatchSetupProgress(WatchSetupVisualStep.COMPLETE, status, paired)

        assertEquals(SetupStepProgress(1, 5), find)
        assertEquals(SetupStepProgress(2, 7), pair)
        assertEquals(SetupStepProgress(3, 7), confirm)
        assertEquals(SetupStepProgress(4, 5), linking)
        assertEquals(SetupStepProgress(5, 5), complete)
        assertTrue(find!!.fraction < pair!!.fraction)
        assertTrue(pair.fraction < confirm!!.fraction)
        assertTrue(confirm.fraction < linking!!.fraction)
        assertTrue(linking.fraction < complete!!.fraction)
    }

    @Test
    fun `pairing with app step advances monotonically across all 7 steps`() {
        val status = WatchStatus.NotInstalled("Pixel Watch 4", "watch-a")
        val steps =
            listOf(
                WatchSetupVisualStep.FIND_WATCH to WatchSetupProgressContext(),
                WatchSetupVisualStep.PAIR_PHONE to WatchSetupProgressContext(sawPairing = true),
                WatchSetupVisualStep.CONFIRM_PHONE to WatchSetupProgressContext(sawPairing = true),
                WatchSetupVisualStep.NOT_INSTALLED to WatchSetupProgressContext(sawPairing = true, sawAppStep = true),
                WatchSetupVisualStep.INSTALL_SENT to WatchSetupProgressContext(sawPairing = true, sawAppStep = true),
                WatchSetupVisualStep.LINKING to WatchSetupProgressContext(sawPairing = true, sawAppStep = true),
                WatchSetupVisualStep.COMPLETE to WatchSetupProgressContext(sawPairing = true, sawAppStep = true),
            )
        var previous = 0f
        steps.forEach { (step, ctx) ->
            val resolved = resolveWatchSetupProgress(step, status, ctx)
            assertTrue(
                resolved != null && resolved.fraction > previous,
                "Step $step did not advance cleanly: $resolved vs $previous",
            )
            previous = resolved.fraction
        }
        assertEquals(1f, previous)
    }
}
