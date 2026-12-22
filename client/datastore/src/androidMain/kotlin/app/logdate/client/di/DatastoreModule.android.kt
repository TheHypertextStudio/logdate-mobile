package app.logdate.client.di

import android.content.Context
import android.content.pm.PackageManager
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Android-specific datastore module implementation
 */
actual val datastoreModule: Module =
    module {
        // Include common datastore module components
        includes(commonDatastoreModule)
        single(named("watchExperienceDefault")) { androidContext().buildDefault("app.logdate.watchExperienceDefault") }
        single(named("quietSaveDefault")) { androidContext().buildDefault("app.logdate.quietSaveDefault") }
        single(named("stickersDefault")) { androidContext().buildDefault("app.logdate.stickersDefault") }
    }

/** Whether this build turns on the feature named by the manifest metadata [key]; false when unset. */
private fun Context.buildDefault(key: String): Boolean =
    runCatching {
        packageManager
            .getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            .metaData
            ?.getBoolean(key, false) ?: false
    }.getOrDefault(false)
