package app.logdate.client.data.people

import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** A flag store that reports Events as [enabled] and every other flag as off. */
internal class EventsFlag(
    private val enabled: Boolean,
) : FeatureFlagStore {
    override fun observe(flag: FeatureFlag): Flow<Boolean> = flowOf(flag == FeatureFlag.EVENTS && enabled)

    override suspend fun setEnabled(
        flag: FeatureFlag,
        enabled: Boolean,
    ) = error("Not writable")
}

/** A flag store whose stored values cannot be read. */
internal object UnreadableFlags : FeatureFlagStore {
    override fun observe(flag: FeatureFlag): Flow<Boolean> =
        flow { throw IllegalStateException("Preferences unreadable") }

    override suspend fun setEnabled(
        flag: FeatureFlag,
        enabled: Boolean,
    ) = error("Not writable")
}
