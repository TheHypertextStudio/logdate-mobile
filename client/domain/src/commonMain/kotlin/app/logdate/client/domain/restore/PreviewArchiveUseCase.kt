package app.logdate.client.domain.restore

import app.logdate.client.domain.export.ExportMetadata
import app.logdate.client.domain.export.ExportSchemaVersion
import app.logdate.client.domain.export.ExportStats
import app.logdate.client.domain.export.archive.ArchiveCounts
import app.logdate.client.domain.export.archive.ArchiveGenerator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.time.Instant

/**
 * Preview data extracted from an export archive's metadata.
 */
data class ArchivePreview(
    val version: ExportSchemaVersion,
    val exportDate: Instant,
    val appVersion: String,
    val stats: ExportStats,
) {
    val hasDrafts: Boolean get() = stats.draftCount > 0
    val hasMedia: Boolean get() = stats.mediaCount > 0
}

/**
 * Parses export archive metadata to produce a lightweight preview
 * without performing the full restore.
 */
class PreviewArchiveUseCase {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    fun preview(metadataJson: String): ArchivePreview {
        if ("format" in json.parseToJsonElement(metadataJson).jsonObject) {
            // Only what the preview shows is read, so a native 3.x manifest, whose contents list roles
            // such as transcription work that 2.x has no name for, previews like a 2.x one.
            val manifest = json.decodeFromString<PreviewManifest>(metadataJson)
            return ArchivePreview(
                version = manifest.schemaVersion,
                exportDate = manifest.exportedAt,
                appVersion = manifest.generator.version,
                stats =
                    ExportStats(
                        journalCount = manifest.counts.journals,
                        noteCount = manifest.counts.notes,
                        draftCount = manifest.counts.drafts,
                        mediaCount = manifest.counts.media,
                        placeCount = manifest.counts.places,
                        locationHistoryCount = manifest.counts.locationSamples,
                        hasProfile = manifest.counts.hasProfile,
                    ),
            )
        }
        val metadata = json.decodeFromString<ExportMetadata>(metadataJson)
        return ArchivePreview(
            version = metadata.version,
            exportDate = metadata.exportDate,
            appVersion = metadata.appVersion,
            stats = metadata.stats,
        )
    }
}

@Serializable
private data class PreviewManifest(
    val schemaVersion: ExportSchemaVersion,
    val exportedAt: Instant,
    val generator: ArchiveGenerator,
    val counts: ArchiveCounts,
)
