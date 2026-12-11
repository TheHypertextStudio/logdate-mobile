package app.logdate.wear.di

import app.logdate.client.datastore.KeyValueStorage
import app.logdate.wear.sync.WearAudioDeliveryStore
import io.mockk.mockk
import org.junit.Test
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.assertNotNull

/** The phone sync manager needs this store; without a binding the watch crashes as soon as sync starts. */
class WearDataGraphTest {
    @Test
    fun audioDeliveryStoreResolvesFromTheDataModule() {
        val graph =
            koinApplication {
                allowOverride(true)
                modules(wearDataModule, module { single<KeyValueStorage> { mockk(relaxed = true) } })
            }
        try {
            assertNotNull(graph.koin.get<WearAudioDeliveryStore>())
        } finally {
            graph.close()
        }
    }
}
