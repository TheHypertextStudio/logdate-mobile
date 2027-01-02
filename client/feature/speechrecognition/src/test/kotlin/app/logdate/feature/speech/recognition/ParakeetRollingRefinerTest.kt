package app.logdate.feature.speech.recognition

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertNull

class ParakeetRollingRefinerTest {
    @Test
    fun `refine swallows OutOfMemoryError so streaming draft survives`() =
        runBlocking {
            val refiner =
                ParakeetRollingRefiner(
                    ensureInitialized = { throw OutOfMemoryError("model load OOM") },
                    transcribe = { error("should not be reached") },
                    checkAvailable = { true },
                )

            assertNull(refiner.refine(FloatArray(512) { 0.1f }))
        }

    @Test
    fun `refine swallows UnsatisfiedLinkError so streaming draft survives`() =
        runBlocking {
            val refiner =
                ParakeetRollingRefiner(
                    ensureInitialized = { true },
                    transcribe = { throw UnsatisfiedLinkError("missing sherpa symbol") },
                    checkAvailable = { true },
                )

            assertNull(refiner.refine(FloatArray(512) { 0.1f }))
        }
}
