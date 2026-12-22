package app.logdate.feature.stickers.segmentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SegmentationContractTest {
    @Test
    fun `none offers no tool and no creation`() {
        val unsupported = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)

        val none = SegmentationCapabilities.None

        assertEquals(unsupported, none.autoSubjects)
        assertEquals(unsupported, none.pickSubject)
        assertEquals(unsupported, none.promptAnything)
        assertFalse(none.canCreate)
    }

    @Test
    fun `creation is allowed unless a platform says otherwise`() {
        val capabilities =
            SegmentationCapabilities(
                autoSubjects = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING),
                pickSubject = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING),
                promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
            )

        assertTrue(capabilities.canCreate)
    }

    @Test
    fun `a failed result carries its segmentation error`() {
        val result = Result.failure<List<SubjectCandidate>>(SegmentationException(SegmentationError.ModelNotReady))

        val exception = assertIs<SegmentationException>(result.exceptionOrNull())

        assertEquals(SegmentationError.ModelNotReady, exception.error)
    }

    @Test
    fun `an unexpected error keeps its reason`() {
        val exception = SegmentationException(SegmentationError.Unexpected("decoder crashed"))

        assertEquals(SegmentationError.Unexpected("decoder crashed"), exception.error)
    }

    @Test
    fun `an exception message names the error case`() {
        assertEquals("ModelNotReady", SegmentationException(SegmentationError.ModelNotReady).message)
        assertEquals("PlayServicesMissing", SegmentationException(SegmentationError.PlayServicesMissing).message)
        assertEquals("DecodeFailed", SegmentationException(SegmentationError.DecodeFailed).message)
    }

    @Test
    fun `an unexpected exception message carries its reason`() {
        val exception = SegmentationException(SegmentationError.Unexpected("decoder crashed"))

        assertEquals("Unexpected: decoder crashed", exception.message)
    }
}
