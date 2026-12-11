package app.logdate.client.sync.di

import app.logdate.client.database.LogDateDatabase
import app.logdate.client.datastore.KeyValueStorage
import app.logdate.client.sync.cloud.di.cloudAccountModule
import app.logdate.client.sync.metadata.SyncRecordStorage
import app.logdate.client.sync.quota.LogDateCloudQuotaManager
import app.logdate.client.sync.quota.LogDateQuotaCalculator
import app.logdate.client.sync.quota.QuotaCalculator
import app.logdate.shared.model.CloudQuotaManager
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Common quota dependencies shared across all platforms.
 */
val quotaModule =
    module {
        single<QuotaCalculator> { LogDateQuotaCalculator(get()) }
        single<CloudQuotaManager> { LogDateCloudQuotaManager(get(), get(), get()) }
    }

/** Names the database-backed storage for sync records that grow with the library. */
val SyncRecords = named("syncRecordStorage")

/**
 * Sync records that grow with the library: media references, upload intents, retry schedules and
 * journal-move checkpoints. Kept out of the shared preferences file; see [SyncRecordStorage].
 */
val syncRecordStorageModule =
    module {
        single<KeyValueStorage>(SyncRecords) { SyncRecordStorage(get<LogDateDatabase>().syncRecordDao(), get()) }
    }

/**
 * Include this module to get access to all sync-related modules.
 */
val allSyncModules =
    module {
        includes(quotaModule, cloudAccountModule)
    }

/**
 * A module for all sync-related dependencies.
 */
expect val syncModule: Module
