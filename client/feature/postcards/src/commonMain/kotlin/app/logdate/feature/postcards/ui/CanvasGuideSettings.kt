package app.logdate.feature.postcards.ui

import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.feature.postcards.model.CanvasGuide
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Which guides are on. The choice is kept on this device and is the same for every canvas. */
interface CanvasGuideSettings {
    val guides: Flow<Set<CanvasGuide>>

    suspend fun set(guides: Set<CanvasGuide>)
}

class StoredCanvasGuideSettings(
    private val preferences: LogdatePreferencesDataSource,
) : CanvasGuideSettings {
    override val guides: Flow<Set<CanvasGuide>> =
        preferences.observeCanvasGuides().map { names ->
            if (names == null) CanvasGuide.default else CanvasGuide.entries.filterTo(mutableSetOf()) { it.name in names }
        }

    override suspend fun set(guides: Set<CanvasGuide>) = preferences.setCanvasGuides(guides.mapTo(mutableSetOf()) { it.name })
}
