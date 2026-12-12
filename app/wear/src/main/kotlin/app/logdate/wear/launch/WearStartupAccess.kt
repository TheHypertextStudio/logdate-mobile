package app.logdate.wear.launch

import android.content.Context
import app.logdate.wear.LogDateWearApplication

internal fun Context.isWearStartupReady(): Boolean =
    (applicationContext as? LogDateWearApplication)?.startup?.state?.value is WearStartupState.Ready

/**
 * Waits for startup, for at most [BACKGROUND_STARTUP_WAIT_MS]. Startup keeps retrying on its own, so
 * background work that can't wait that long returns and asks to run again later.
 */
internal suspend fun Context.awaitWearStartup(): Boolean = awaitWearStartupWithin(BACKGROUND_STARTUP_WAIT_MS)

internal suspend fun Context.awaitWearStartupWithin(timeoutMs: Long): Boolean {
    val startup = (applicationContext as? LogDateWearApplication)?.startup ?: return false
    return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { startup.awaitReady() } == true
}

private const val BACKGROUND_STARTUP_WAIT_MS = 30_000L

/** Bounds remote-command readiness so a timed-out handoff cannot start playback much later. */
internal suspend fun Context.resolveWearServiceKoin(readinessTimeoutMs: Long = 1_000L): org.koin.core.Koin? {
    if (!awaitWearStartupWithin(readinessTimeoutMs)) return null
    return try {
        org.koin.java.KoinJavaComponent
            .getKoin()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        io.github.aakira.napier.Napier
            .w("Watch dependencies are unavailable", error)
        null
    }
}

/** The application startup removal path, shared with cold-entry regression tests. */
internal suspend fun restoreWearRemoval(koin: org.koin.core.Koin) {
    val marker = koin.get<app.logdate.wear.sync.v2.removal.WatchRemovalLock>().state()
    if (marker != "wiping" && marker?.startsWith("wiping:") != true &&
        marker?.startsWith("wiping-revoked:") != true
    ) {
        return
    }
    val recovery = koin.get<app.logdate.wear.sync.v2.removal.WatchRemovalRecovery>()
    recovery.restore()
    check(recovery.finish()) { "Watch removal is still pending" }
}
