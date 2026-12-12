package app.logdate.client.launch

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Runs [start] once, as the process's first activity is about to be created, then stops listening.
 *
 * Android also starts this process with no UI: for a WorkManager job, a broadcast, a watch message
 * or the backup agent during a restore. Those processes must not open the journal or start device
 * work just because the process started. Pre-creation still runs before the activity's own
 * `onCreate`, so the journal starts opening as early as a launch allows.
 */
internal fun Application.startOnFirstActivity(start: () -> Unit) {
    registerActivityLifecycleCallbacks(FirstActivityStartup(this, start))
}

private class FirstActivityStartup(
    private val application: Application,
    private val start: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private var started = false

    override fun onActivityPreCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        if (started) return
        started = true
        application.unregisterActivityLifecycleCallbacks(this)
        start()
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
