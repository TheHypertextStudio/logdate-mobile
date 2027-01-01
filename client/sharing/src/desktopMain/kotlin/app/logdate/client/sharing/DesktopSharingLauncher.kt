package app.logdate.client.sharing

import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.desktopMediaFileResolver
import app.logdate.client.repository.journals.JournalRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import java.awt.Desktop
import java.io.File
import java.net.URI
import kotlin.uuid.Uuid

/**
 * Desktop implementation of the SharingLauncher interface.
 *
 * Provides sharing functionality for desktop platforms.
 *
 * @param journalRepository Repository for accessing journal data
 * @param coroutineScope Scope for launching coroutines
 */
class DesktopSharingLauncher(
    private val journalRepository: JournalRepository,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Main),
    private val mediaFiles: MediaFileResolver = desktopMediaFileResolver(),
) : SharingLauncher {
    override val canShareMedia: Boolean = false

    override fun shareContent(
        text: String?,
        mediaUris: List<String>,
        title: String?,
        chooserTitle: String?,
        actions: List<ShareAction>,
    ) {
        if (!text.isNullOrBlank() && text.startsWith("http")) {
            coroutineScope.launch(Dispatchers.IO) {
                runCatching {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                        Desktop.getDesktop().browse(URI(text))
                    }
                }.onFailure { Napier.e("Failed to share content on desktop", it) }
            }
            return
        }
        Napier.w { "Generic sharing is not yet supported on desktop" }
    }

    override fun shareMemoryDay(
        date: LocalDate,
        summary: String,
        mediaUris: List<String>,
    ) {
        Napier.w { "Memory sharing is not yet supported on desktop" }
    }

    /**
     * Shares a journal to Instagram as a story.
     *
     * On desktop, this attempts to open the browser to Instagram, though
     * it may not support Instagram story sharing directly.
     *
     * @param journalId The ID of the journal to share.
     * @param theme The theme to use for the shared content
     */
    override fun shareJournalToInstagram(
        journalId: Uuid,
        theme: ShareTheme,
    ) {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI("https://instagram.com"))
                }
            } catch (e: Exception) {
                // Handle the exception
            }
        }
    }

    /**
     * Shares a journal using the system share functionality.
     *
     * On desktop, this opens the default browser with the journal link.
     *
     * @param journalId The ID of the journal to share
     */
    override fun shareJournalLink(journalId: Uuid) {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val journal =
                    journalRepository.observeJournalById(journalId).firstOrNull()
                        ?: throw IllegalArgumentException("Journal with ID $journalId does not exist")

                val url = journalShareUrl(journal.id)

                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI(url))
                }
            } catch (e: Exception) {
                // Handle the exception
            }
        }
    }

    override fun shareJournalQrCode(journalId: Uuid) {
        shareJournalLink(journalId)
    }

    /**
     * @throws UnsupportedOperationException This operation is not supported on desktop.
     */
    override fun sharePhotoToInstagramFeed(photoId: String): Unit =
        throw UnsupportedOperationException("Sharing photos to Instagram is not supported on desktop")

    /**
     * @throws UnsupportedOperationException This operation is not supported on desktop.
     */
    override fun shareVideoToInstagramFeed(videoId: String): Unit =
        throw UnsupportedOperationException("Sharing videos to Instagram is not supported on desktop")

    /**
     * Gets a file URL for stored media, or [uid] unchanged when it names no local file.
     *
     * @param uid A stored media reference
     */
    override fun getUriFromMedia(uid: String): String = mediaFiles.filePath(uid)?.let { File(it).toURI().toString() } ?: uid
}
