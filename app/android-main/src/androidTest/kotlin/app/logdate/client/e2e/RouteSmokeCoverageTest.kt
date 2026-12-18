package app.logdate.client.e2e

import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.navigation.appNavSavedStateConfiguration
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.modules.SerializersModuleCollector
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.reflect.KClass
import kotlin.test.assertEquals

/** Fails when a destination is registered for navigation but has no case in [RouteSmokeCases]. */
@RunWith(AndroidJUnit4::class)
class RouteSmokeCoverageTest {
    @Test
    fun everyRegisteredDestinationHasASmokeCase() {
        val registered = registeredDestinations().mapNotNull { it.qualifiedName }.toSortedSet()
        val covered = RouteSmokeCases.all.mapNotNull { it::class.qualifiedName }.toSortedSet()
        assertEquals(registered, covered, "Add each missing destination to RouteSmokeCases")
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun registeredDestinations(): List<KClass<*>> {
        val found = mutableListOf<KClass<*>>()
        appNavSavedStateConfiguration.serializersModule.dumpTo(
            object : SerializersModuleCollector {
                override fun <T : Any> contextual(
                    kClass: KClass<T>,
                    provider: (typeArgumentsSerializers: List<KSerializer<*>>) -> KSerializer<*>,
                ) = Unit

                override fun <Base : Any, Sub : Base> polymorphic(
                    baseClass: KClass<Base>,
                    actualClass: KClass<Sub>,
                    actualSerializer: KSerializer<Sub>,
                ) {
                    if (baseClass == NavKey::class) found += actualClass
                }

                override fun <Base : Any> polymorphicDefaultSerializer(
                    baseClass: KClass<Base>,
                    defaultSerializerProvider: (value: Base) -> kotlinx.serialization.SerializationStrategy<Base>?,
                ) = Unit

                override fun <Base : Any> polymorphicDefaultDeserializer(
                    baseClass: KClass<Base>,
                    defaultDeserializerProvider: (className: String?) -> kotlinx.serialization.DeserializationStrategy<Base>?,
                ) = Unit
            },
        )
        return found
    }
}
