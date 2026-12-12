package app.logdate.wear

import android.app.Application
import app.logdate.client.data.notes.StoredMediaReferenceMigrationLauncher
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.encryption.DatabasePassphraseProvider
import app.logdate.client.database.journalDatabaseFile
import app.logdate.client.datastore.LogDateConfigDataSource
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.device.restore.nativeRestoreDeliveryCompletions
import app.logdate.client.device.restore.retainedJournalPassphraseFile
import app.logdate.client.media.audio.RecordingNotificationDecorator
import app.logdate.client.notifications.LogDateNotificationChannelKey
import app.logdate.client.notifications.LogDateNotificationRegistrar
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.SyncableJournalNotesRepository
import app.logdate.wear.di.wearAudioModule
import app.logdate.wear.di.wearCloudSyncModule
import app.logdate.wear.di.wearDataModule
import app.logdate.wear.di.wearExperienceModule
import app.logdate.wear.di.wearIdentityModule
import app.logdate.wear.di.wearSyncV2Module
import app.logdate.wear.di.wearV2Module
import app.logdate.wear.launch.FeatureSwitch
import app.logdate.wear.launch.JournalSetAside
import app.logdate.wear.launch.SetAsideJournalRecovery
import app.logdate.wear.launch.StorageReserve
import app.logdate.wear.launch.WearStartup
import app.logdate.wear.launch.WearStartupObservers
import app.logdate.wear.launch.WearStartupState
import app.logdate.wear.launch.openSetAsideJournal
import app.logdate.wear.launch.restoreWearRemoval
import app.logdate.wear.recording.OngoingRecordingDecorator
import app.logdate.wear.recording.WearRecordingRecovery
import app.logdate.wear.reminders.LegacyPromptAlarms
import app.logdate.wear.reminders.WatchReminders
import app.logdate.wear.reminders.applyReminderBridging
import app.logdate.wear.sync.WatchSyncScheduler
import app.logdate.wear.sync.WearDeadLetterMigration
import app.logdate.wear.sync.v2.WatchStateMirror
import app.logdate.wear.sync.v2.link.WatchLinkCoordinator
import app.logdate.wear.sync.v2.media.WatchMediaPrefetchScheduler
import app.logdate.wear.sync.v2.removal.WatchRemovalLock
import app.logdate.wear.sync.v2.window.WindowReconciler
import app.logdate.wear.v2.firstrun.FirstRunStore
import app.logdate.wear.v2.phone.SharedPhoneLink
import app.logdate.wear.v2.surfaces.SurfaceCoordinator
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import java.io.File

/**
 * Application class for LogDate Wear OS app.
 *
 * Initializes:
 * - Koin dependency injection
 * - Napier logging
 * - Audio recording modules
 *
 * It also supplies the recording notification's decorator, which shows a recording on the watch
 * face as an Ongoing Activity while the new watch app is on.
 */
class LogDateWearApplication :
    Application(),
    RecordingNotificationDecorator.Provider {
    internal val startupWorkScope get() = startupScope
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var launchedAtMs = 0L
    private val observers = WearStartupObservers()
    private val storageReserve by lazy { StorageReserve(File(noBackupFilesDir, STORAGE_RESERVE_FILE)) }
    internal val startup =
        WearStartup(
            scope = startupScope,
            openStorage = {
                val koin =
                    org.koin.java.KoinJavaComponent
                        .getKoin()
                koin.get<LogDateDatabase>()
            },
            restoreRemoval = {
                restoreWearRemoval(
                    org.koin.java.KoinJavaComponent
                        .getKoin(),
                )
            },
            recoverRecording = {
                // Set-aside moments go back first, so a recording one of them holds is never saved twice.
                recoverSetAsideJournals()
                recoverInterruptedRecordings(launchedAtMs)
                storageReserve.refill()
            },
            startObservers = { startReadyObservers() },
            setAsideJournal = {
                val keyBackup = retainedJournalPassphraseFile(this)
                JournalSetAside(
                    databaseFile = journalDatabaseFile(this),
                    setAsideRoot = File(noBackupFilesDir, SET_ASIDE_FOLDER),
                    keyBackups = listOf(keyBackup, File("${keyBackup.path}.part")),
                ).setAside()
            },
            freeSpace = {
                // Scratch copies of set-aside journals are rebuilt on demand; the reserve exists for this.
                File(noBackupFilesDir, "$SET_ASIDE_FOLDER-scratch").deleteRecursively()
                storageReserve.release()
            },
        )

    /** WATCH_EXPERIENCE_V2 for code that can't suspend, such as the recording notification. */
    internal val newWatchApp: FeatureSwitch by lazy {
        FeatureSwitch(
            featureFlags =
                org.koin.java.KoinJavaComponent
                    .getKoin()
                    .get(),
            flag = FeatureFlag.WATCH_EXPERIENCE_V2,
        )
    }

    override val recordingNotificationDecorator: RecordingNotificationDecorator by lazy {
        OngoingRecordingDecorator(enabled = { startup.state.value is WearStartupState.Ready && newWatchApp.isOn })
    }

    override fun onCreate() {
        super.onCreate()
        launchedAtMs = System.currentTimeMillis()

        Napier.base(DebugAntilog())

        startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@LogDateWearApplication)
            modules(
                wearDataModule,
                wearIdentityModule,
                wearAudioModule,
                wearExperienceModule,
                wearV2Module,
                wearSyncV2Module,
                wearCloudSyncModule,
            )
        }

        listOf(LogDateNotificationChannelKey.AUDIO_PLAYBACK, LogDateNotificationChannelKey.AUDIO_RECORDING).forEach {
            channel,
            ->
            runCatching {
                LogDateNotificationRegistrar(this).registerChannel(channel)
            }.onFailure { error ->
                Napier.w("Failed to register Wear notification channel ${channel.id} on app startup", error)
            }
        }

        startup.start()
        prewarmPhoneLookup()
        startupScope.launch {
            nativeRestoreDeliveryCompletions().drop(1).collect { startup.start() }
        }
        startupScope.launch {
            startup.state.first { it is WearStartupState.Ready }
            startSurfaces()
        }
    }

    /**
     * Starts looking for the phone while the app opens, on a watch whose first run hasn't finished, so
     * the first run's phone step doesn't wait for a lookup of its own. It needs no storage.
     */
    private fun prewarmPhoneLookup() {
        try {
            val koin =
                org.koin.java.KoinJavaComponent
                    .getKoin()
            if (!koin.get<FirstRunStore>().isComplete()) koin.get<SharedPhoneLink>().prewarm()
        } catch (error: Exception) {
            Napier.w("Couldn't start looking for the phone early; the first run looks when it opens", error)
        }
    }

    private fun startReadyObservers() {
        observers.start("pending-watch-removal") {
            startupScope.launch {
                try {
                    org.koin.java.KoinJavaComponent
                        .getKoin()
                        .get<app.logdate.wear.sync.v2.removal.WatchRemovalEvents>()
                        .replayPending(this@LogDateWearApplication)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Napier.w("Pending watch removal will be retried on the next connection", error)
                }
            }
        }
        observers.start(
            "media-migration",
        ) {
            org.koin.java.KoinJavaComponent
                .getKoin()
                .get<StoredMediaReferenceMigrationLauncher>()
                .start()
        }
        val scope =
            org.koin.java.KoinJavaComponent
                .getKoin()
                .get<CoroutineScope>()
        observers.start("feature-switch") { newWatchApp.start(scope) }
        startSync()
        runCatching { LegacyPromptAlarms.cancel(this) }
            .onFailure { error -> Napier.w("Failed to remove the legacy journal prompts", error) }
        applyReminderBridging(this)
    }

    /** Puts the moments of journals that were set aside at an earlier launch back into the journal. */
    private suspend fun recoverSetAsideJournals() {
        val setAside = File(noBackupFilesDir, SET_ASIDE_FOLDER)
        if (!setAside.isDirectory) return
        try {
            val koin =
                org.koin.java.KoinJavaComponent
                    .getKoin()
            val scratch = File(noBackupFilesDir, "$SET_ASIDE_FOLDER-scratch")
            scratch.deleteRecursively()
            val restored =
                SetAsideJournalRecovery(
                    setAsideRoot = setAside,
                    open = { folder ->
                        val keys = koin.get<DatabasePassphraseProvider>().getPassphraseCandidates()
                        try {
                            openSetAsideJournal(this, folder, keys, scratch)
                        } finally {
                            keys.forEach { it.fill(0) }
                        }
                    },
                    notes = koin.get<JournalNotesRepository>() as SyncableJournalNotesRepository,
                    outbox = koin.get(),
                    captureGuard = koin.get<WatchRemovalLock>(),
                ).recoverAll()
            if (restored > 0) Napier.i("Restored $restored moment(s) from set-aside journals")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e("Restoring set-aside journals failed; their files stay for the next launch", error)
        }
    }

    /**
     * Saves recordings a killed process left behind. Only files written before this launch are
     * touched, so a recording started right away is never mistaken for one of them.
     */
    private suspend fun recoverInterruptedRecordings(launchedAtMs: Long) {
        try {
            val recovery =
                org.koin.java.KoinJavaComponent
                    .getKoin()
                    .get<WearRecordingRecovery>()
            val recovered = recovery.recover(modifiedBefore = launchedAtMs)
            if (recovered > 0) Napier.i("Recovered $recovered interrupted recording(s)")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e("Recovering interrupted recordings failed; files are retained", error)
        }
    }

    /**
     * Puts captures an older version dropped after repeated failures back in the outbox, wakes the
     * watch whenever something in it is due, and follows the phone's state.
     */
    private fun startSync() {
        val koin =
            org.koin.java.KoinJavaComponent
                .getKoin()
        val scope = koin.get<CoroutineScope>()
        observers.start("state-mirror") { koin.get<WatchStateMirror>().start(scope) }
        observers.start("window") { koin.get<WindowReconciler>().start(scope) }
        observers.start("media-prefetch") { koin.get<WatchMediaPrefetchScheduler>().start(scope) }
        observers.start("account-link") { scope.launch { resumeAccountLink(koin) } }
        observers.start("reminders") { scope.launch { newWatchApp.state.collect { restoreReminders(koin.get()) } } }
        observers.start("sync") {
            scope.launch {
                requeueSetAsideCaptures(koin.get())
                koin.get<WatchSyncScheduler>().start(this)
            }
        }
    }

    /** Loads the saved server first, so a link finished now is not undone by the saved one arriving later. */
    private suspend fun resumeAccountLink(koin: org.koin.core.Koin) {
        try {
            koin.get<LogDateConfigDataSource>().awaitConfigurationLoaded()
            koin.get<WatchLinkCoordinator>().resumeInstall()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Finishing the phone's account link failed; the phone links this watch again", e)
        }
    }

    private suspend fun requeueSetAsideCaptures(migration: WearDeadLetterMigration) {
        try {
            val requeued = migration.migrate()
            if (requeued > 0) Napier.i("Queued $requeued capture(s) again that an older version set aside")
        } catch (e: Exception) {
            Napier.e("Queueing set-aside captures again failed", e)
        }
    }

    /** Listens for workouts again after an update or a cleared Health Services registration, while reminders are on. */
    private suspend fun restoreReminders(reminders: WatchReminders) {
        try {
            reminders.restore()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Restoring reminders at start failed", e)
        }
    }

    private fun startSurfaces() {
        val koin =
            org.koin.java.KoinJavaComponent
                .getKoin()
        koin.get<SurfaceCoordinator>().start(koin.get<CoroutineScope>())
    }
}

/** Where journals that couldn't be opened are kept, under the app's no-backup folder. */
private const val SET_ASIDE_FOLDER = "journal-set-aside"
private const val STORAGE_RESERVE_FILE = "storage-reserve"
