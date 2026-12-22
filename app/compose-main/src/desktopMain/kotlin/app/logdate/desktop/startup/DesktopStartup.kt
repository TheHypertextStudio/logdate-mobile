@file:Suppress("ktlint:standard:function-naming")

package app.logdate.desktop.startup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.ApplicationScope
import app.logdate.buildLogDateImageLoader
import app.logdate.client.data.notes.StoredMediaReferenceMigrationLauncher
import app.logdate.client.data.notes.drafts.EntryDraftMirror
import app.logdate.client.database.DesktopJournal
import app.logdate.client.database.desktopJournalNeedsExistingKey
import app.logdate.client.device.storage.requireExistingDeviceKey
import app.logdate.client.media.storage.desktopMediaFileResolver
import app.logdate.desktop.LogDateApplication
import app.logdate.desktop.rememberApplicationState
import app.logdate.di.appModule
import app.logdate.feature.core.settings.account.recovery.AutomaticAccountRecovery
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.KoinIsolatedContext
import org.koin.compose.koinInject
import org.koin.core.KoinApplication
import org.koin.core.context.GlobalContext
import org.koin.core.module.Module
import org.koin.dsl.koinApplication

/** Opens the journal, then shows LogDate. Until it is open, or when it cannot be, shows the startup window. */
@Composable
internal fun ApplicationScope.DesktopStartup() {
    val startup = remember { DesktopStartupCoordinator { openDesktopServices(appModule) } }
    val state by startup.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(startup) { startup.open() }

    val ready = state as? DesktopStartupState.Ready
    if (ready == null) {
        DesktopStartupWindow(state, onRetry = { scope.launch { startup.open() } }, onQuit = ::exitApplication)
        return
    }
    KoinIsolatedContext(ready.services) {
        SingletonImageLoader.setSafe { context -> buildLogDateImageLoader(context, desktopMediaFileResolver()) }
        val mediaReferenceMigration = koinInject<StoredMediaReferenceMigrationLauncher>()
        LaunchedEffect(mediaReferenceMigration) { mediaReferenceMigration.start() }
        val draftMirror = koinInject<EntryDraftMirror>()
        LaunchedEffect(draftMirror) { draftMirror.start() }
        val accountRecovery = koinInject<AutomaticAccountRecovery>()
        LaunchedEffect(accountRecovery) { accountRecovery.start() }
        LogDateApplication(rememberApplicationState())
    }
}

/**
 * Opens the journal before any other service starts, because several start on their own and would otherwise
 * reach for a journal that cannot be opened. A failure closes what was opened, so the next try starts clean.
 */
private suspend fun openDesktopServices(module: Module): KoinApplication =
    withContext(Dispatchers.IO) {
        if (desktopJournalNeedsExistingKey()) requireExistingDeviceKey()
        val services = koinApplication(createEagerInstances = false) { modules(module) }
        var journal: DesktopJournal? = null
        try {
            journal = services.koin.get<DesktopJournal>()
            GlobalContext.startKoin(services)
        } catch (failure: Throwable) {
            services.koin.getOrNull<Job>()?.cancel()
            journal?.close()
            if (GlobalContext.getOrNull() === services.koin) GlobalContext.stopKoin() else services.close()
            throw failure
        }
    }
