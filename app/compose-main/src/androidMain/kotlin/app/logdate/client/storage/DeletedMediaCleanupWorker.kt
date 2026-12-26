package app.logdate.client.storage

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.logdate.client.device.restore.PostRestoreDetector
import app.logdate.client.device.restore.retainedJournalWorkspace
import app.logdate.client.media.storage.AndroidMediaCollector
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit

/**
 * Erases the photos, videos and recordings of deleted entries, about a day after the deletion.
 *
 * It does nothing while a journal is being restored, or when an earlier journal is kept beside this
 * one, because either can use files this journal's records don't mention.
 */
internal class DeletedMediaCleanupWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters),
    KoinComponent {
    override suspend fun doWork(): Result {
        try {
            if (anotherJournalMayUseFiles()) return Result.success()
            val erased = get<AndroidMediaCollector>().collect()
            if (erased > 0) Napier.i("Erased $erased files of deleted entries")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Every file is still there. The next run tries again.
            Napier.w("Could not erase the files of deleted entries", error)
        }
        return Result.success()
    }

    private suspend fun anotherJournalMayUseFiles(): Boolean =
        retainedJournalWorkspace(applicationContext).current() != null ||
            PostRestoreDetector(applicationContext).pendingMediaQuarantineId() != null

    companion object {
        private const val WORK_NAME = "logdate:storage:deleted-media"
        private const val PERIOD_HOURS = 6L

        /** Safe to call on every start: the schedule already there is kept. */
        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<DeletedMediaCleanupWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
            WorkManager
                .getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
