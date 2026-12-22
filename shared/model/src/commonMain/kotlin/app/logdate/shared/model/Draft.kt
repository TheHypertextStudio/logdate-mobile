package app.logdate.shared.model

import app.logdate.util.UuidSerializer
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Represents a draft of an editor session that can be serialized and saved.
 */
@Serializable
data class EditorDraft(
    val id:
        @Serializable(with = UuidSerializer::class)
        Uuid = Uuid.random(),
    val blocks: List<SerializableEntryBlock> = emptyList(),
    val selectedJournalIds: List<
        @Serializable(with = UuidSerializer::class)
        Uuid,
    > = emptyList(),
    val createdAt: Instant = Clock.System.now(),
    val lastModifiedAt: Instant = Clock.System.now(),
)

/**
 * Serializable representation of an entry block for storing drafts.
 */
@Serializable
sealed class SerializableEntryBlock {
    abstract val id:
        @Serializable(with = UuidSerializer::class)
        Uuid
    abstract val timestamp: Instant
    abstract val locationLat: Double?
    abstract val locationLng: Double?
    abstract val altitude: Double?
}

@Serializable
data class SerializableTextBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val content: String = "",
) : SerializableEntryBlock()

@Serializable
data class SerializableHandwritingBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val document: HandwritingDocument,
) : SerializableEntryBlock()

@Serializable
data class SerializableImageBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val uri: String? = null,
    val caption: String = "",
    val presentation: PhotoPresentation = PhotoPresentation.EdgeToEdge,
    /** What the picture shows, for people who can't see it. */
    val altText: String = "",
) : SerializableEntryBlock()

@Serializable
data class SerializableVideoBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val uri: String? = null,
    val thumbnailUri: String? = null,
    val caption: String = "",
    val presentation: PhotoPresentation = PhotoPresentation.EdgeToEdge,
    /** What the picture shows, for people who can't see it. */
    val altText: String = "",
) : SerializableEntryBlock()

@Serializable
data class SerializableAudioBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val uri: String? = null,
    val duration: Long = 0L,
    val transcription: String? = null,
) : SerializableEntryBlock()

@Serializable
data class SerializableCameraBlock(
    override val id:
        @Serializable(with = UuidSerializer::class)
        Uuid,
    override val timestamp: Instant,
    override val locationLat: Double? = null,
    override val locationLng: Double? = null,
    override val altitude: Double? = null,
    val uri: String? = null,
) : SerializableEntryBlock()

/**
 * This draft's text blocks joined into one string, newline-separated.
 *
 * Drafts can hold photo, video, audio, and camera blocks alongside text, but those carry no
 * readable text of their own -- this is the draft's written content, used for the cloud sync
 * payload and anywhere else a draft needs a short readable stand-in.
 */
fun EditorDraft.textContent(): String =
    blocks
        .filterIsInstance<SerializableTextBlock>()
        .joinToString("\n") { it.content }
