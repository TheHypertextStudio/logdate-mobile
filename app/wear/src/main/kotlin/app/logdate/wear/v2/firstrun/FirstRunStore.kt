package app.logdate.wear.v2.firstrun

import android.content.Context
import androidx.core.content.edit

/** Whether this watch has been through its first run. */
interface FirstRunStore {
    fun isComplete(): Boolean

    fun markComplete()
}

/**
 * Keeps the answer in shared preferences. A watch that finished the earlier app's setup counts as
 * done, so switching apps never shows a second first run.
 */
class SharedPreferencesFirstRunStore(
    context: Context,
) : FirstRunStore {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val earlierSetup = context.getSharedPreferences(EARLIER_SETUP_PREFERENCES, Context.MODE_PRIVATE)

    override fun isComplete(): Boolean =
        preferences.getBoolean(KEY_COMPLETE, false) || earlierSetup.getBoolean(EARLIER_SETUP_COMPLETE, false)

    override fun markComplete() {
        preferences.edit { putBoolean(KEY_COMPLETE, true) }
    }

    private companion object {
        const val PREFERENCES = "wear_first_run"
        const val KEY_COMPLETE = "complete"
        const val EARLIER_SETUP_PREFERENCES = "wear_onboarding"
        const val EARLIER_SETUP_COMPLETE = "onboarding_complete"
    }
}
