@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.launch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaPayload
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.compose.koinInject
import platform.Foundation.NSData
import platform.Foundation.NSItemProvider
import platform.Foundation.dataWithContentsOfURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.uuid.Uuid

/** UIKit holds picker delegates weakly, so each one is retained here until its picker closes. */
private val activePhotoPickers = mutableSetOf<StickerPhotoPickerDelegate>()

/** The chosen photo's item provider stays readable after the picker closes, so the caller copies it later. */
@Composable
actual fun rememberSystemPhotoPicker(
    onPhoto: (PickedPhoto) -> Unit,
    onCancel: () -> Unit,
    onError: () -> Unit,
): (() -> Unit)? {
    val mediaManager: MediaManager = koinInject()
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    val currentOnCancel by rememberUpdatedState(onCancel)
    val currentOnError by rememberUpdatedState(onError)
    return remember(mediaManager) {
        present@{
            val host = topViewController()
            if (host == null) {
                Napier.e("No view controller to present the photo picker from")
                currentOnError()
                return@present
            }
            val delegate =
                StickerPhotoPickerDelegate { provider ->
                    if (provider == null) {
                        currentOnCancel()
                    } else {
                        currentOnPhoto(PickedPhoto { savePickedPhoto(provider, mediaManager) })
                    }
                }
            activePhotoPickers += delegate
            val configuration =
                PHPickerConfiguration().apply {
                    filter = PHPickerFilter.imagesFilter()
                    selectionLimit = 1
                }
            val picker = PHPickerViewController(configuration = configuration)
            picker.delegate = delegate
            host.presentViewController(picker, animated = true, completion = null)
        }
    }
}

private class StickerPhotoPickerDelegate(
    private val onFinished: (NSItemProvider?) -> Unit,
) : NSObject(),
    PHPickerViewControllerDelegateProtocol {
    override fun picker(
        picker: PHPickerViewController,
        didFinishPicking: List<*>,
    ) {
        picker.dismissViewControllerAnimated(true, completion = null)
        activePhotoPickers -= this
        onFinished((didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider)
    }
}

private class PickedImage(
    val bytes: ByteArray,
    val extension: String,
)

private suspend fun savePickedPhoto(
    provider: NSItemProvider,
    mediaManager: MediaManager,
): String? {
    if (!provider.hasItemConformingToTypeIdentifier(IMAGE_TYPE)) return null
    val picked = loadImageFile(provider) ?: return null
    return try {
        mediaManager.saveMedia(
            MediaPayload(
                fileName = "sticker-source-${Uuid.random()}.${picked.extension}",
                mimeType = imageMimeType(picked.extension),
                sizeBytes = picked.bytes.size.toLong(),
                data = picked.bytes,
            ),
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Napier.e("Saving the chosen photo failed", error)
        null
    }
}

/** The picker's temporary file only exists inside the completion handler, so it is read there. */
private suspend fun loadImageFile(provider: NSItemProvider): PickedImage? =
    suspendCancellableCoroutine { continuation ->
        provider.loadFileRepresentationForTypeIdentifier(typeIdentifier = IMAGE_TYPE) { url, error ->
            if (error != null) Napier.w("Loading the chosen photo failed: ${error.localizedDescription}")
            val data = url?.let { NSData.dataWithContentsOfURL(it) }
            val extension = url?.pathExtension?.lowercase()?.ifEmpty { null } ?: "jpg"
            val picked = data?.let { PickedImage(it.toByteArray(), extension) }
            if (continuation.isActive) continuation.resume(picked)
        }
    }

private const val IMAGE_TYPE = "public.image"
