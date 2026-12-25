package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import androidx.savedstate.serialization.SavedStateConfiguration
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.library.navigation.LibraryOverviewRoute
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import kotlin.test.Test
import kotlin.test.assertEquals

abstract class RemovedPageNavigationStateTest {
    @Serializable
    private data class RemovedRoute(
        val id: String,
    ) : NavKey

    @Test
    fun `a session saved on a page the app no longer has opens the library`() {
        val serializer = ListSerializer(PolymorphicSerializer(NavKey::class))
        val olderVersion =
            SavedStateConfiguration {
                serializersModule =
                    SerializersModule {
                        polymorphic(NavKey::class) {
                            subclass(HomeRoute::class, HomeRoute.serializer())
                            subclass(RemovedRoute::class, RemovedRoute.serializer())
                        }
                    }
            }
        val saved = encodeToSavedState(serializer, listOf(HomeRoute, RemovedRoute("1")), olderVersion)

        assertEquals(
            listOf(HomeRoute, LibraryOverviewRoute),
            decodeFromSavedState(serializer, saved, appNavSavedStateConfiguration),
        )
    }
}
