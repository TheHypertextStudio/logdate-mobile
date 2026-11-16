package app.logdate.feature.core.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.compose.koinInject

/**
 * Whether each [FeatureFlag] is on for this installation, read when the app starts and followed for
 * as long as it runs.
 *
 * [enabled] is `null` only until the stored value has been read for the first time. A page opened
 * after that starts from the stored value: someone who has a feature on sees no empty frame, and a
 * page for a feature that is off is never composed. A flag that is not available for launch is
 * always off, and a stored value that cannot be read counts as off.
 */
class FeatureSwitches(
    featureFlags: FeatureFlagStore,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val switches: Map<FeatureFlag, StateFlow<Boolean?>> =
        FeatureFlag.entries.associateWith { flag ->
            featureFlags
                .observe(flag)
                .map<Boolean, Boolean?> { it }
                .catch { error ->
                    Napier.e("Could not read whether ${flag.key} is turned on", error)
                    emit(false)
                }.stateIn(scope, SharingStarted.Eagerly, initialValue = null)
        }

    /** The stored value of [flag], or `null` until it has been read. */
    fun enabled(flag: FeatureFlag): StateFlow<Boolean?> = switches.getValue(flag)
}

/**
 * Whether [flag] is turned on for this installation, or `null` until the stored value has been
 * read.
 *
 * Settings lists a feature's row and category only for `true`. A route for the feature renders
 * nothing for `null`, so someone who has it on is not sent back while the value loads, and closes
 * for `false`.
 */
@Composable
internal fun rememberFeatureEnabled(
    flag: FeatureFlag,
    featureSwitches: FeatureSwitches = koinInject(),
): Boolean? {
    val enabled by featureSwitches.enabled(flag).collectAsStateWithLifecycle()
    return enabled
}

/**
 * Which Settings rows exist only in some installations: People while it is turned on in Labs, and
 * Events once this release offers it. Events stays listed while it is off, because its own page
 * holds the switch that turns it back on.
 */
internal data class OptionalSettingsRows(
    val people: Boolean,
    val events: Boolean,
)

/**
 * The optional Settings rows for this installation. People stays out until its stored value is read.
 *
 * @param eventsAvailable whether this release offers Events; defaults to [FeatureFlag.isAvailable]
 */
@Composable
internal fun rememberOptionalSettingsRows(
    featureSwitches: FeatureSwitches = koinInject(),
    eventsAvailable: Boolean = FeatureFlag.EVENTS.isAvailable,
): OptionalSettingsRows =
    OptionalSettingsRows(
        people = rememberFeatureEnabled(FeatureFlag.PEOPLE, featureSwitches) == true,
        events = eventsAvailable,
    )
