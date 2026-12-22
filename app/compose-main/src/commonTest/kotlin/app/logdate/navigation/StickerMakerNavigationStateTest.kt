package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

abstract class StickerMakerNavigationStateTest {
    private val serializer = ListSerializer(PolymorphicSerializer(NavKey::class))

    private fun assertRestores(stack: List<NavKey>) {
        val saved = encodeToSavedState(serializer, stack, appNavSavedStateConfiguration)

        assertEquals(stack, decodeFromSavedState(serializer, saved, appNavSavedStateConfiguration))
    }

    @Test
    fun `a maker opened from a photo survives saved state restoration`() {
        val photo = Uuid.random()
        assertRestores(
            listOf(
                HomeRoute,
                MediaDetailRoute(photo),
                StickerMakerRoute(sourceUri = "file:///lake.jpg", sourceNoteId = Uuid.random().toString()),
            ),
        )
    }

    @Test
    fun `a maker opened without a photo survives saved state restoration`() {
        assertRestores(listOf(HomeRoute, StickerMakerRoute()))
    }
}
