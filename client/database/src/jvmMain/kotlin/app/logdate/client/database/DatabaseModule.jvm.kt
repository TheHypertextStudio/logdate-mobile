package app.logdate.client.database

import org.koin.core.module.Module
import org.koin.dsl.module

actual val databaseModule: Module =
    module {
        single { openDesktopJournal(get()).also(::closeAtExit) }
        single { get<DesktopJournal>().database }
        includes(daosModule)
    }
