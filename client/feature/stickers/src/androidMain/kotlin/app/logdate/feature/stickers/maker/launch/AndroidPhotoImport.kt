package app.logdate.feature.stickers.maker.launch

import app.logdate.client.media.ManagedMediaImporter
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

/**
 * The photo at [sourceUri], copied into LogDate's own media through the [ManagedMediaImporter]
 * `mediaModule` binds, the same one the editor uses, when [PickedPhoto.copy] is called.
 */
internal fun pickedPhoto(
    importer: ManagedMediaImporter,
    sourceUri: String,
): PickedPhoto = PickedPhoto { importPhoto(importer, sourceUri) }

/** The managed copy's URI, or null when the photo could not be copied (logged). */
private suspend fun importPhoto(
    importer: ManagedMediaImporter,
    sourceUri: String,
): String? =
    try {
        importer.import(sourceUri)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Napier.e("Copying a photo for a sticker failed", error)
        null
    }
