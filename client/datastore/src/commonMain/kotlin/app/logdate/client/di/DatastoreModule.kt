package app.logdate.client.di

import app.logdate.client.datastore.DataStoreKeyValueStorage
import app.logdate.client.datastore.KeyValueStorage
import app.logdate.client.datastore.LogDateConfigDataSource
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.datastore.createDataStore
import app.logdate.client.datastore.featureflags.DataStoreFeatureFlagStore
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Module for the app-wide datastore.
 * Platform-specific implementations will provide the actual datastores.
 */
expect val datastoreModule: Module

/**
 * Common parts of the datastore module that are shared across all platforms
 */
val commonDatastoreModule =
    module {
        // Create main DataStore instance
        single(named("mainDataStore")) {
            createDataStore()
        }

        // Provide KeyValueStorage implementation backed by DataStore
        single<KeyValueStorage> {
            DataStoreKeyValueStorage(get(named("mainDataStore")))
        }

        // Create namespaced key-value stores for different parts of the app
        factory<KeyValueStorage>(named("deviceKeyValueStorage")) {
            DataStoreKeyValueStorage(get(named("mainDataStore")))
        }

        factory<KeyValueStorage>(named("userKeyValueStorage")) {
            DataStoreKeyValueStorage(get(named("mainDataStore")))
        }

        // Legacy data source (will be migrated to use KeyValueStorage)
        factory {
            LogdatePreferencesDataSource(get(named("mainDataStore")))
        }

        single<FeatureFlagStore> {
            DataStoreFeatureFlagStore(
                get(named("mainDataStore")),
                defaultOverrides =
                    buildMap {
                        if (getOrNull<Boolean>(named("watchExperienceDefault")) == true) {
                            put(FeatureFlag.WATCH_EXPERIENCE_V2, true)
                        }
                        if (getOrNull<Boolean>(named("quietSaveDefault")) == true) {
                            put(FeatureFlag.QUIET_SAVE, true)
                        }
                        if (getOrNull<Boolean>(named("stickersDefault")) == true) {
                            put(FeatureFlag.STICKERS, true)
                        }
                    },
            )
        }

        single {
            LogDateConfigDataSource(
                dataStore = get(named("mainDataStore")),
                configRepository = get(),
                scope = get(),
            )
        }
    }
