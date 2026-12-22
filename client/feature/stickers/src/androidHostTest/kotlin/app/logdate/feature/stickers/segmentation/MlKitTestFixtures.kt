package app.logdate.feature.stickers.segmentation

import android.graphics.Bitmap
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.Subject
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import java.nio.FloatBuffer
import kotlin.test.assertIs

/** A decoded photo of transparent pixels: the session reads its size and row length, nothing else. */
internal fun testBitmap(
    width: Int,
    height: Int,
): Bitmap =
    mockk<Bitmap>(relaxed = true) {
        every { this@mockk.width } returns width
        every { this@mockk.height } returns height
        every { this@mockk.rowBytes } returns width * 4
    }

/** `InputImage.fromBitmap` reads the Android clock, which the host JVM does not have. Call `unmockkAll` afterwards. */
internal fun stubInputImages() {
    mockkStatic(InputImage::class)
    every { InputImage.fromBitmap(any(), any()) } returns mockk<InputImage>()
}

/** `MlKitException`'s constructor checks its message with `TextUtils`, which the host JVM does not have. */
internal fun mlKitException(
    errorCode: Int,
    message: String,
): MlKitException =
    mockk<MlKitException> {
        every { this@mockk.errorCode } returns errorCode
        every { this@mockk.message } returns message
    }

/** A subject whose confidence values are [confidences], row by row; null models a subject without a mask. */
internal fun testSubject(
    startX: Int,
    startY: Int,
    width: Int,
    height: Int,
    confidences: FloatArray?,
): Subject = Subject(confidences?.let(FloatBuffer::wrap), null, width, height, startX, startY)

internal fun testResult(vararg subjects: Subject): SubjectSegmentationResult = SubjectSegmentationResult(subjects.toList(), null, null)

/** The error a failed session operation carries. */
internal fun Result<*>.segmentationError(): SegmentationError = assertIs<SegmentationException>(exceptionOrNull()).error
