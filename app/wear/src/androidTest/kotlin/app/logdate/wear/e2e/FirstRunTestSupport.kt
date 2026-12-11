package app.logdate.wear.e2e

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.wear.v2.firstrun.SharedPreferencesFirstRunStore

/** Marks the watch's first run as done, so the new app opens on Today as it does for a returning person. */
internal fun skipWatchFirstRun() {
    SharedPreferencesFirstRunStore(InstrumentationRegistry.getInstrumentation().targetContext).markComplete()
}

/** Forgets that the first run was done, here and in the earlier app, so the next launch opens on Welcome. */
internal fun resetWatchFirstRun() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    context
        .getSharedPreferences("wear_first_run", Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    context
        .getSharedPreferences("wear_onboarding", Context.MODE_PRIVATE)
        .edit()
        .remove("onboarding_complete")
        .commit()
}
