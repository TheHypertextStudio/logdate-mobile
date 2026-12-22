package app.logdate.client.stickerkit.di

import app.logdate.client.stickerkit.StickerBaker
import app.logdate.client.stickerkit.bake.DefaultStickerBaker
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs

class StickerKitModuleTest {
    @Test
    fun `the module provides the baker`() {
        val application = koinApplication { modules(stickerKitModule) }

        assertIs<DefaultStickerBaker>(application.koin.get<StickerBaker>())
        application.close()
    }
}
