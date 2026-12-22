package app.logdate.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.OpenResult
import app.logdate.feature.stickers.segmentation.SegmentationCapabilities
import app.logdate.feature.stickers.segmentation.SegmentationError
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.UnavailableReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** The Make a sticker action reads the stickers flag before anything touches the segmentation engine. */
@OptIn(ExperimentalTestApi::class)
class MakeStickerActionTest {
    private class StickersFlag(
        enabled: Boolean,
    ) : FeatureFlagStore {
        private val stickers = MutableStateFlow(enabled)

        override fun observe(flag: FeatureFlag): Flow<Boolean> = if (flag == FeatureFlag.STICKERS) stickers else flowOf(flag.defaultEnabled)

        override suspend fun setEnabled(
            flag: FeatureFlag,
            enabled: Boolean,
        ) {
            if (flag == FeatureFlag.STICKERS) stickers.value = enabled
        }
    }

    /** Counts every read of its capabilities, which is what starts Android's Play services check. */
    private class CountingEngine(
        capabilities: SegmentationCapabilities,
    ) : StickerSegmentationEngine {
        private val current = MutableStateFlow(capabilities)
        var capabilityReads = 0
            private set

        override val engineId: String = "counting"

        override val capabilities: StateFlow<SegmentationCapabilities>
            get() {
                capabilityReads++
                return current
            }

        override fun prepare(): Flow<ModelDownloadStatus> = flowOf(ModelDownloadStatus.Completed)

        override suspend fun open(imageUri: String): OpenResult = OpenResult.Failed(SegmentationError.DecodeFailed)
    }

    private val automatic =
        SegmentationCapabilities(
            autoSubjects = Capability.Available,
            pickSubject = Capability.Available,
            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
        )

    private class Outcome(
        val action: ((String, Uuid?) -> Unit)?,
        val enginesResolved: Int,
    )

    private fun offeredAction(
        flagEnabled: Boolean,
        engine: CountingEngine,
    ): Outcome {
        var resolved = 0
        var action: ((String, Uuid?) -> Unit)? = null
        val application =
            koinApplication {
                modules(
                    module {
                        single<FeatureFlagStore> { StickersFlag(flagEnabled) }
                        single<StickerSegmentationEngine> {
                            resolved++
                            engine
                        }
                    },
                )
            }
        try {
            runDesktopComposeUiTest {
                setContent { KoinIsolatedContext(application) { action = rememberMakeStickerAction {} } }
                waitForIdle()
            }
        } finally {
            application.close()
        }
        return Outcome(action, resolved)
    }

    @Test
    fun withStickersOffTheEngineIsNeverResolvedOrRead() {
        val engine = CountingEngine(automatic)

        val outcome = offeredAction(flagEnabled = false, engine = engine)

        assertNull(outcome.action)
        assertEquals(0, outcome.enginesResolved)
        assertEquals(0, engine.capabilityReads)
    }

    @Test
    fun withStickersOnAnEngineThatCanCreateOffersTheAction() {
        val outcome = offeredAction(flagEnabled = true, engine = CountingEngine(automatic))

        assertNotNull(outcome.action)
    }

    @Test
    fun withStickersOnAnEngineThatCannotCreateOffersNothing() {
        val outcome = offeredAction(flagEnabled = true, engine = CountingEngine(SegmentationCapabilities.None))

        assertNull(outcome.action)
    }
}
