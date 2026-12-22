package app.logdate.client.domain.restore.archive3

import app.logdate.client.domain.export.archive.ArchiveDraft
import app.logdate.client.domain.export.archive.ArchiveNote
import app.logdate.client.domain.export.archive.ArchivePath
import app.logdate.client.domain.export.archive.ArchivePathAllocator
import app.logdate.client.domain.export.archive.ArchiveSnapshot
import app.logdate.client.domain.export.archive.MediaFileNamer
import app.logdate.client.domain.export.archive.MediaReferences
import app.logdate.client.domain.export.archive.MediaResolution
import app.logdate.client.domain.export.archive.MediaResolver
import app.logdate.client.domain.export.archive.MediaSourceOpener
import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.domain.export.archive.mediaRequests
import app.logdate.client.domain.export.archive.toArchiveDraft
import app.logdate.client.domain.export.archive.toArchiveNote
import app.logdate.client.domain.export.archive.toArchivePlace
import app.logdate.client.domain.export.archive.toArchiveProfile
import app.logdate.client.domain.export.archive.toArchiveSample
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.location.LocationHistoryItem
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.Journal
import app.logdate.shared.model.Place
import app.logdate.shared.model.profile.LogDateProfile
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.Source
import kotlin.uuid.Uuid

/** A source original selected by the frozen Android journal snapshot. */
data class NativeArchive3Original(
    val reference: String,
    val bytes: Long,
    val sha256: String,
    val open: () -> Source,
)

/**
 * One recording's unfinished transcription job, carried by archive 3.1. [sourcePhase] uses the native
 * phase names the receiver resumes. The writer binds the job to the SHA-256 of the note's archived
 * original, so the receiver can tell the job covers exactly the bytes it received.
 */
data class NativeArchive3TranscriptionWork(
    val id: Uuid,
    val entryId: Uuid,
    val sourcePhase: Phase,
    val baseTranscriptRevision: Int?,
    val attempts: Int,
) {
    init {
        require(attempts >= 0 && (baseTranscriptRevision ?: 0) >= 0)
    }

    /** The portable status follows from the phase, as the 3.1 schema requires. */
    enum class Phase(
        val status: String,
    ) {
        QUEUED("queued"),
        RUNNING("queued"),
        COMPLETED("queued"),
        RETRY("retry"),
        REFINING("paused"),
    }
}

/** Reads only immutable, already-censused source content; the callback owns the source fence. */
data class NativeArchive3SnapshotInput(
    val exportedAt: String,
    val journals: List<Journal>,
    val notes: List<JournalNote>,
    val noteSourceLocationMetadata: Map<Uuid, String> = emptyMap(),
    val journalIdsByNote: Map<Uuid, List<Uuid>>,
    val drafts: List<EditorDraft>,
    val profile: LogDateProfile,
    val places: List<Place.UserDefined>,
    val placeSourceTimes: Map<Uuid, Pair<Long, Long>> = emptyMap(),
    val semanticPlaces: JsonArray = JsonArray(emptyList()),
    val locationHistory: List<LocationHistoryItem>,
    val originals: List<NativeArchive3Original>,
    val unsupportedPopulatedCategories: Set<String>,
    val validateContext: () -> Unit,
    val transcriptionWork: List<NativeArchive3TranscriptionWork> = emptyList(),
)

/** Uses the established archive projections while requiring every original and category to survive. */
object NativeArchive3SnapshotWriter {
    private val json =
        Json {
            encodeDefaults = true
            explicitNulls = false
        }

    /** Every ink field is written, so the receiver never has to know Android's defaults. */
    private val inkJson = Json { encodeDefaults = true }

    suspend fun write(
        input: NativeArchive3SnapshotInput,
        container: StagingDirectoryArchiveContainer,
    ) {
        try {
            require(input.unsupportedPopulatedCategories.isEmpty()) {
                "Native transfer cannot retain: ${input.unsupportedPopulatedCategories.sorted().joinToString()}"
            }
            val noteIdCounts = input.notes.groupingBy { it.uid }.eachCount()
            require(input.noteSourceLocationMetadata.keys.all { noteIdCounts[it] == 1 }) {
                "Native transfer note location metadata has no matching source note"
            }
            require(input.places.map { it.id }.toSet() == input.placeSourceTimes.keys && input.places.size == input.placeSourceTimes.size) {
                "Native transfer place timestamps are incomplete"
            }
            input.validateContext()
            val sources = input.originals.associateBy { it.reference }
            require(sources.size == input.originals.size)
            val snapshot =
                ArchiveSnapshot(
                    input.journals,
                    input.notes,
                    input.journalIdsByNote,
                    input.drafts,
                    input.profile,
                    input.places,
                    input.locationHistory,
                    null,
                    "3.0",
                    emptySet(),
                )
            val resolution =
                MediaResolver(MediaSourceOpener { reference -> sources[reference]?.open?.invoke() }, MediaFileNamer(ArchivePathAllocator()))
                    .resolve(snapshot.mediaRequests(TimeZone.UTC))
            require(!resolution.hasOmittedFiles && resolution.files.size == sources.size) { "Native original is unavailable" }
            NativeArchive3Writer.write(exportSource(input, sources, resolution), container)
        } catch (failure: Throwable) {
            runCatching { container.discard() }
            throw failure
        }
    }

    private fun exportSource(
        input: NativeArchive3SnapshotInput,
        sources: Map<String, NativeArchive3Original>,
        resolution: MediaResolution,
    ): NativeArchive3ExportSource {
        val journalIds = input.journals.map { it.id }.toSet()
        require(
            input.journalIdsByNote.values
                .flatten()
                .all { it in journalIds },
        )
        val media = MediaReferences(resolution)
        val ink = handwritingOriginals(input.notes)
        return NativeArchive3ExportSource(
            exportedAt = input.exportedAt,
            journals =
                input.journals.map {
                    NativeArchive3JournalRecord(
                        it.id.toString(),
                        it.title,
                        it.description,
                        it.isFavorited,
                        it.created.toString(),
                        it.lastUpdated.toString(),
                    )
                },
            notes = archiveNotes(input, media, ink),
            drafts = JsonArray(input.drafts.map { json.encodeToJsonElement(it.toArchiveDraft(media).withDescriptionsInCaptions()) }),
            media =
                resolution.files.map { file ->
                    val original = sources.getValue(file.reference)
                    NativeArchive3MediaSource(file.path, file.type.mimeType, original.bytes, original.sha256, original.open)
                } + ink.values,
            places = archivePlaces(input),
            semanticPlaces = input.semanticPlaces,
            profile = input.profile.toArchiveProfile()?.let { json.encodeToJsonElement(it) as JsonObject },
            locationSamples = archiveSamples(input.locationHistory),
            transcriptionWork = input.transcriptionWork,
            unsupportedPopulatedCategories = input.unsupportedPopulatedCategories,
            validateContext = input.validateContext,
        )
    }

    /**
     * Archive 3.2 carries each handwriting note's ink as that note's original, encoded once so the bytes
     * written and the digest recorded agree. Ink this app could not read has no faithful copy and is refused.
     */
    private fun handwritingOriginals(notes: List<JournalNote>): Map<Uuid, NativeArchive3MediaSource> =
        notes.filterIsInstance<JournalNote.Handwriting>().associate { note ->
            require(note.unreadableContent == null) { "Native transfer cannot retain unreadable handwriting" }
            val bytes = inkJson.encodeToString(HandwritingDocument.serializer(), note.document).encodeToByteArray()
            note.uid to
                NativeArchive3MediaSource(
                    ArchivePath.of("media/handwriting/${note.uid}.json"),
                    NATIVE_HANDWRITING_MEDIA_TYPE,
                    bytes.size.toLong(),
                    bytes.toByteString().sha256().hex(),
                ) { Buffer().write(bytes) }
        }

    private fun archiveNotes(
        input: NativeArchive3SnapshotInput,
        media: MediaReferences,
        ink: Map<Uuid, NativeArchive3MediaSource>,
    ): JsonArray =
        JsonArray(
            input.notes.map { note ->
                val archive = note.toArchiveNote(input.journalIdsByNote[note.uid].orEmpty(), media).withDescriptionInCaption()
                val payload = json.encodeToJsonElement(archive) as JsonObject
                JsonObject(
                    buildMap {
                        putAll(payload - setOf("handwriting", "unreadableHandwriting"))
                        ink[note.uid]?.let { original ->
                            put(
                                "media",
                                buildJsonObject {
                                    put("status", "included")
                                    put("path", original.path.value)
                                    put("mediaType", original.mediaType)
                                },
                            )
                        }
                        put("nativePrimaryJournalId", JsonPrimitive(input.journalIdsByNote[note.uid]?.firstOrNull()?.toString()))
                        input.noteSourceLocationMetadata[note.uid]?.let { put("nativeAndroidLocationMetadata", JsonPrimitive(it)) }
                    },
                )
            },
        )

    private fun archivePlaces(input: NativeArchive3SnapshotInput): JsonArray =
        JsonArray(
            input.places.map { place ->
                val payload = json.encodeToJsonElement(place.toArchivePlace()) as JsonObject
                val (createdAt, updatedAt) = input.placeSourceTimes.getValue(place.id)
                JsonObject(
                    payload +
                        buildMap {
                            put("nativeCreatedAtMilliseconds", JsonPrimitive(createdAt))
                            put("nativeUpdatedAtMilliseconds", JsonPrimitive(updatedAt))
                            place.category?.let { put("category", JsonPrimitive(it)) }
                        },
                )
            },
        )

    private fun archiveSamples(history: List<LocationHistoryItem>): List<JsonObject> =
        history.map { item ->
            val projected = json.encodeToJsonElement(item.toArchiveSample()) as JsonObject
            JsonObject(
                projected +
                    buildMap {
                        put("sampleId", JsonPrimitive(item.sampleId))
                        put("userId", JsonPrimitive(item.userId))
                        put("deviceId", JsonPrimitive(item.deviceId))
                        item.activityType?.let { put("activityType", JsonPrimitive(it)) }
                        item.timeZoneId?.let { put("timeZoneId", JsonPrimitive(it)) }
                        // Archive 3.2 reading detail; any of these makes the writer choose 3.2.
                        item.provider?.let { put("provider", JsonPrimitive(it)) }
                        item.speedAccuracyMetersPerSecond?.let {
                            put(
                                "speedAccuracyMetersPerSecond",
                                JsonPrimitive(it.toString().toDouble()),
                            )
                        }
                        item.verticalAccuracyMeters?.let { put("verticalAccuracyMeters", JsonPrimitive(it.toString().toDouble())) }
                        item.elapsedRealtimeNanos?.let { put("elapsedRealtimeNanos", JsonPrimitive(it)) }
                    },
            )
        }
}

/**
 * Archive 3 is shared byte for byte with the Apple app and has no field for what a photo or video shows,
 * so the description moves with the caption: it becomes the caption when there is none, and its last
 * paragraph otherwise. The person's words arrive either way.
 */
private fun ArchiveNote.withDescriptionInCaption(): ArchiveNote = copy(caption = captionWithDescription(caption, altText), altText = null)

private fun ArchiveDraft.withDescriptionsInCaptions(): ArchiveDraft =
    copy(blocks = blocks.map { it.copy(caption = captionWithDescription(it.caption, it.altText), altText = null) })

private fun captionWithDescription(
    caption: String?,
    altText: String?,
): String? {
    if (altText.isNullOrBlank() || altText.trim() == caption?.trim()) return caption
    return if (caption.isNullOrBlank()) altText else "$caption\n\n$altText"
}
