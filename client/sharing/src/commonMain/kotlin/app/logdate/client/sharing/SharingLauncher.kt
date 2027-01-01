package app.logdate.client.sharing

import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

/**
 * Secondary action surfaced inside the platform share sheet alongside the main share target.
 *
 * On Android 14+, these map to native `ChooserAction` entries so targets like Copy, Print, or
 * pivoting between transcript text and audio stay inside the system sharesheet.
 */
sealed interface ShareAction {
    val label: String

    data class CopyText(
        override val label: String,
        val text: String,
    ) : ShareAction

    data class ShareText(
        override val label: String,
        val text: String,
        val title: String? = null,
        val chooserTitle: String? = null,
    ) : ShareAction

    data class ShareMedia(
        override val label: String,
        val mediaUris: List<String>,
        val title: String? = null,
        val chooserTitle: String? = null,
    ) : ShareAction

    data class PrintText(
        override val label: String,
        val text: String,
        val title: String? = null,
    ) : ShareAction
}

interface SharingLauncher {
    /** Whether [shareContent] can hand photos, videos and recordings to other apps on this device. */
    val canShareMedia: Boolean get() = true

    /**
     * Shares arbitrary text and/or media using the platform share surface.
     */
    fun shareContent(
        text: String? = null,
        mediaUris: List<String> = emptyList(),
        title: String? = null,
        chooserTitle: String? = null,
        actions: List<ShareAction> = emptyList(),
    )

    /**
     * Shares a memory from a specific day using the system share sheet.
     *
     * @param date The date of the memory to share
     * @param summary A text summary of the memory, used as share content
     */
    fun shareMemoryDay(
        date: LocalDate,
        summary: String = "",
        mediaUris: List<String> = emptyList(),
    )

    /**
     * Shares a journal to Instagram as a story.
     *
     * @param journalId The ID of the journal to share. If the journal does not exist, an exception
     * will be thrown.
     * @param theme The theme to use for the shared content
     */
    fun shareJournalToInstagram(
        journalId: Uuid,
        theme: ShareTheme = ShareTheme.Light,
    )

    /**
     * Shares a journal using the system share sheet.
     *
     * @param journalId The ID of the journal to share. If the journal does not exist, an exception
     * will be thrown.
     */
    fun shareJournalLink(journalId: Uuid)

    /**
     * Shares a journal QR code using the system share sheet.
     *
     * @param journalId The ID of the journal to share. If the journal does not exist, an exception
     * will be thrown.
     */
    fun shareJournalQrCode(journalId: Uuid)

    /**
     * Triggers the app to share a photo to Instagram.
     *
     * This method will trigger the Instagram app to open and share the photo. The given photo ID
     * must exist. If the image does not exist, an exception will be thrown.
     *
     * @param photoId The ID of the photo to share
     */
    fun sharePhotoToInstagramFeed(photoId: String)

    /**
     * Triggers the app to share a video to Instagram.
     *
     * This method will trigger the Instagram app to open and share the video. The given video ID
     * must exist. If the video does not exist, an exception will be thrown.
     *
     * @param videoId The ID of the video to share
     */
    fun shareVideoToInstagramFeed(videoId: String)

    /**
     * Gets a URI for a media file by its ID.
     *
     * @param uid The ID of the media file
     * @return A platform-specific URI representation
     */
    fun getUriFromMedia(uid: String): Any
}
