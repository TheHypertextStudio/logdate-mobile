package app.logdate.client.stickerkit.bake

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.client.stickerkit.TestArtwork
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * Bakes a 1024 px die-cut sticker end to end (outline, drawing, encoding) with every cache
 * missing. The 200 ms target for PNG is checked only when STICKER_KIT_STRICT_PERF=1, because
 * shared CI machines run several builds at once and a hard 200 ms gate there would fail for
 * reasons unrelated to this code. Without the variable the test still catches regressions an
 * order of magnitude large. WebP is measured against the loose budget only: Skia's encoder is
 * lossy and slower, and sharing uses PNG.
 */
class BakePerformanceTest {
    private val artwork =
        TestArtwork.draw(1024, 768) {
            drawCircle(TestArtwork.Orange, radius = 300f, center = Offset(400f, 384f))
            drawCircle(Color(0xFF5B8DEF), radius = 160f, center = Offset(820f, 300f))
        }

    @Test
    fun `baking a 1024 px sticker stays within budget`() =
        runTest(timeout = 2.minutes) {
            val baker =
                DefaultStickerBaker(
                    loader = { artwork },
                    outlines = OutlineCache(),
                    cache = BakedStickerCache(FakeFileSystem(), "/baked".toPath()),
                    encoder = platformStickerImageEncoder(),
                )

            val png = medianMillis(baker, BakeFormat.PNG)
            val webp = medianMillis(baker, BakeFormat.WEBP)
            val strict = System.getenv(STRICT_ENV) == "1"
            val pngBudget = if (strict) STRICT_PNG_BUDGET_MS else LOOSE_BUDGET_MS

            assertTrue(png <= pngBudget, "PNG bake median $png ms exceeds $pngBudget ms (WebP median $webp ms)")
            assertTrue(webp <= LOOSE_BUDGET_MS, "WebP bake median $webp ms exceeds $LOOSE_BUDGET_MS ms")
        }

    private suspend fun medianMillis(
        baker: StickerBaker,
        format: BakeFormat,
    ): Long {
        repeat(WARM_UP_RUNS) { run -> baker.bake(uncached("warm-$format-$run"), StickerStyle.Default, SIZE_PX, format) }
        val samples =
            (0 until MEASURED_RUNS).map { run ->
                val mark = TimeSource.Monotonic.markNow()
                assertNotNull(baker.bake(uncached("run-$format-$run"), StickerStyle.Default, SIZE_PX, format))
                mark.elapsedNow().inWholeMilliseconds
            }
        return samples.sorted()[samples.size / 2]
    }

    /** A distinct URI and no SHA-256, so both the outline and baked caches miss. */
    private fun uncached(name: String) = StickerArtwork("file:///perf/$name.png", "", 1024, 768)

    private companion object {
        const val STRICT_ENV = "STICKER_KIT_STRICT_PERF"
        const val STRICT_PNG_BUDGET_MS = 200L
        const val LOOSE_BUDGET_MS = 1_000L
        const val SIZE_PX = 1024
        const val WARM_UP_RUNS = 3
        const val MEASURED_RUNS = 5
    }
}
