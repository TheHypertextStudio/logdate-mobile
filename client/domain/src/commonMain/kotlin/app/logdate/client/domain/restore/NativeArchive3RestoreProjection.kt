package app.logdate.client.domain.restore

import app.logdate.client.domain.export.ExportSchemaVersion
import app.logdate.client.domain.export.archive.ArchiveCounts
import app.logdate.client.domain.export.archive.ArchiveGenerator
import app.logdate.client.domain.export.archive.ArchiveJournal
import app.logdate.client.domain.export.archive.ArchiveJournalFile
import app.logdate.client.domain.export.archive.ArchiveJson
import app.logdate.client.domain.export.archive.ArchiveManifest
import app.logdate.client.domain.export.archive.ArchiveOwner
import app.logdate.client.domain.export.archive.ArchiveScope
import app.logdate.client.domain.restore.archive3.NativeArchive3Bundle
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.floor
import kotlin.time.Instant

/**
 * Projects an admitted native 3.x archive onto the 2.x records that restore already applies.
 *
 * A 3.x archive is the 2.x layout plus the sending app's own values (`native*` fields). The projection
 * keeps what the person sees in that app: a note's current text is `nativeText` when present, a note
 * whose creation time was never recorded takes its time from `nativeDateSeconds`, and a draft's edited
 * text replaces the block text it edits. Everything else is the 2.x record already in the file, so the
 * merge, media and recovery rules are exactly the ones a 2.x archive gets.
 *
 * Unfinished transcription work (3.1) is not carried: the partial transcript stays on its note, and
 * Android transcribes the recording itself. Android semantic places in a 3.x archive are not restored,
 * the same as in a 2.x archive.
 *
 * A 3.2 handwriting note's original is its ink document. 2.x keeps that document inside the note, so the
 * projection moves it there and leaves the ink file out of the media the restore copies. Place categories
 * and location reading detail are not restored yet: 2.x restore has no field for them, for Android's own
 * backups as much as for these.
 */
internal fun NativeArchive3Bundle.toRestorableV2(): V2RestoreBundle {
    val media = JsonArray(media.filterNot { it.jsonObject.string("path") in handwriting })
    val exportedAt = Instant.parse(manifest.string("exportedAt"))
    val generator = manifest.getValue("generator").jsonObject
    val restorableManifest =
        ArchiveManifest(
            schemaVersion = ExportSchemaVersion.V2_1,
            exportedAt = exportedAt,
            exportTimeZone = manifest.string("exportTimeZone"),
            generator = ArchiveGenerator(generator.string("name"), generator.string("version")),
            owner = ArchiveOwner(manifest["owner"]?.jsonObject?.optionalString("displayName")),
            scope = ArchiveScope(complete = true),
            counts =
                ArchiveCounts(
                    journals = journals.size,
                    notes = notes.size,
                    drafts = drafts.size,
                    media = media.size,
                    places = places.size,
                    locationSamples = locationSamples.size,
                    hasProfile = profile != null,
                ),
            contents = emptyList(),
        )
    return V2RestoreBundle(
        manifestJson = ArchiveJson.document.encodeToString(ArchiveManifest.serializer(), restorableManifest),
        journalsJson =
            ArchiveJson.document.encodeToString(
                ArchiveJournalFile.serializer(),
                ArchiveJournalFile(projectJournals(exportedAt)),
            ),
        notesJson = document("notes", JsonArray(notes.map { projectNote(it.jsonObject, handwriting) })),
        draftsJson = document("drafts", JsonArray(drafts.map { projectDraft(it.jsonObject) })),
        profileJson = profile?.let { document("profile", it) },
        placesJson = places.takeIf { it.isNotEmpty() }?.let { document("places", it) },
        locationHistoryJsonLines = locationSamples.takeIf { it.isNotEmpty() }?.joinToString("") { "$it\n" },
        mediaInventoryJson = document("files", media),
        mediaIntegrity =
            media.associate { raw ->
                val file = raw.jsonObject
                file.string("path") to
                    ArchiveMediaIntegrity(
                        bytes = requireNotNull(file.getValue("bytes").jsonPrimitive.longOrNull),
                        sha256 = file.string("sha256"),
                        mediaType = file.string("mediaType"),
                    )
            },
    )
}

private fun NativeArchive3Bundle.projectJournals(exportedAt: Instant): List<ArchiveJournal> =
    journals.map { record ->
        // The source's own creation time comes first; the native app's clock only fills a gap.
        val created =
            record.createdAt?.let(Instant::parse)
                ?: record.nativeCreatedAtMilliseconds?.let(Instant::fromEpochMilliseconds)
                ?: record.updatedAt?.let(Instant::parse)
                ?: exportedAt
        ArchiveJournal(
            id = record.id,
            title = record.title,
            description = record.description.orEmpty(),
            createdAt = created,
            updatedAt = record.updatedAt?.let(Instant::parse) ?: created,
            favorite = record.favorite ?: false,
        )
    }

private fun projectNote(
    note: JsonObject,
    handwriting: Map<String, JsonObject>,
): JsonObject {
    val fields = note.toMutableMap()
    if (note.string("type") == "handwriting") {
        fields["handwriting"] = handwriting.getValue(note.getValue("media").jsonObject.string("path"))
        fields.remove("media")
    }
    note["nativeText"]?.let { current ->
        fields[if (note.string("type") == "text") "text" else "caption"] = current
    }
    val created =
        note["createdAt"]?.takeUnless { it == JsonNull }
            ?: JsonPrimitive(
                nativeDate(requireNotNull(note.getValue("nativeDateSeconds").jsonPrimitive.doubleOrNull)).toString(),
            )
    fields["createdAt"] = created
    // The native app's own last edit wins over the source metadata it kept.
    val updated = if ("nativeUpdatedAt" in note) note.getValue("nativeUpdatedAt") else note["updatedAt"]
    fields["updatedAt"] = updated?.takeUnless { it == JsonNull } ?: created
    return JsonObject(fields)
}

private fun projectDraft(draft: JsonObject): JsonObject {
    val edits =
        (draft["nativeEditedText"] as? JsonArray)
            ?.associate { raw -> raw.jsonObject.string("blockId") to raw.jsonObject.getValue("text") }
            .orEmpty()
    if (edits.isEmpty()) return draft
    val blocks =
        (draft.getValue("blocks") as JsonArray).map { raw ->
            val block = raw.jsonObject
            edits[block.string("id")]?.let { JsonObject(block + ("text" to it)) } ?: block
        }
    return JsonObject(draft + ("blocks" to JsonArray(blocks)))
}

/** Seconds since 1970 as the native app stored them, as an instant rounded to the nanosecond. */
private fun nativeDate(seconds: Double): Instant {
    require(seconds.isFinite()) { "Invalid native note time" }
    val whole = floor(seconds)
    val nanos = floor((seconds - whole) * 1_000_000_000 + 0.5).toLong()
    return Instant.fromEpochSeconds(whole.toLong(), nanos)
}

private fun document(
    key: String,
    value: JsonElement,
): String = JsonObject(mapOf(key to value)).toString()

private fun JsonObject.string(key: String): String =
    requireNotNull(getValue(key).jsonPrimitive.takeIf { it.isString }?.content)

private fun JsonObject.optionalString(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
