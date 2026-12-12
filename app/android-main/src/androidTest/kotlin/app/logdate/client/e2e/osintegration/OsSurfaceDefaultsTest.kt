package app.logdate.client.e2e.osintegration

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.ensureLogDateApplicationStarted
import app.logdate.client.platform.PlatformComponentToggler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * What a fresh installation offers before anyone touches a flag: every flag-gated tile, widget
 * receiver, and bubble component is enabled exactly when its flag is on by default.
 *
 * The components are declared `android:enabled="false"`, so a flag that defaults on only reaches a
 * new installation if startup enables them. Run it on its own, on a Gradle Managed Device that has
 * just installed the app, because a test that turns a flag on first would hide a missing default.
 */
@RunWith(AndroidJUnit4::class)
class OsSurfaceDefaultsTest {
    @Test fun freshInstallationEnablesTheComponentsOfFlagsThatDefaultOn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ensureLogDateApplicationStarted(context.applicationContext as Application)
        val store = GlobalContext.get().get<FeatureFlagStore>()
        PlatformComponentToggler.osIntegrationComponents.forEach { (flag, classNames) ->
            val expected = runBlocking { store.isEnabled(flag) }
            assertEquals("$flag on a fresh installation", flag.defaultEnabled, expected)
            classNames.forEach { className ->
                assertComponentSettles(context.packageManager, ComponentName(context, className), expected)
            }
        }
    }

    private fun assertComponentSettles(
        packageManager: PackageManager,
        component: ComponentName,
        enabled: Boolean,
    ) {
        val settleMs =
            InstrumentationRegistry.getArguments().getString("logdate.osSurfaceTimeoutMs")?.toLongOrNull() ?: SETTLE_MS
        val deadline = System.currentTimeMillis() + settleMs
        var state = packageManager.getComponentEnabledSetting(component)
        while (System.currentTimeMillis() < deadline) {
            state = packageManager.getComponentEnabledSetting(component)
            // A component left at its manifest default is disabled: every one of these is declared off.
            if ((state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) == enabled) return
            Thread.sleep(POLL_MS)
        }
        throw AssertionError(
            "${component.className} should be ${if (enabled) "enabled" else "disabled"}, but its state is $state",
        )
    }

    private companion object {
        const val SETTLE_MS = 10_000L
        const val POLL_MS = 250L
    }
}
