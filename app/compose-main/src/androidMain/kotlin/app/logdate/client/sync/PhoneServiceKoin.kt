package app.logdate.client.sync

import android.content.Context
import app.logdate.client.LogDateApplication
import app.logdate.client.launch.ApplicationStartupCoordinator
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Opens durable storage, if no activity has yet, and waits for it before resolving watch work; retries
 * early Koin registration races. A watch message can start this process with no UI.
 */
internal suspend fun resolvePhoneServiceKoin(): org.koin.core.Koin? {
    repeat(3) { attempt ->
        try {
            val koin =
                org.koin.java.KoinJavaComponent
                    .getKoin()
            val application = koin.get<Context>().applicationContext as? LogDateApplication
            if (application != null && !ApplicationStartupCoordinator.start(application).awaitReady()) return null
            return koin
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (attempt < 3 - 1) {
                Napier.d("Koin not ready (attempt ${attempt + 1}/$3), retrying...")
                delay(500L)
            }
        }
    }
    return null
}
