package app.logdate.feature.editor.ui.drop

import android.content.Context
import app.logdate.client.media.AndroidManagedMediaDiscarder
import app.logdate.client.media.AndroidManagedMediaImportSource
import app.logdate.client.media.ManagedMediaImporter
import app.logdate.client.media.ManagedMediaPublicationCustody
import app.logdate.client.media.MediaManager

/**
 * Copies each of [uris], files another app shared by drag and drop, the clipboard, or the keyboard,
 * into LogDate's private media store.
 */
internal suspend fun importIntoEntry(
    context: Context,
    mediaManager: MediaManager,
    publicationCustody: ManagedMediaPublicationCustody,
    uris: List<String>,
): EntryMediaImport {
    val importer =
        ManagedMediaImporter(
            mediaManager = mediaManager,
            source = AndroidManagedMediaImportSource(context),
            discardManagedMedia = AndroidManagedMediaDiscarder(context, mediaManager)::discard,
            publicationCustody = publicationCustody,
        )
    return importEntryFiles(uris, importer::import)
}
