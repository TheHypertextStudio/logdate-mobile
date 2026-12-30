package app.logdate.client.media.audio.models

import io.github.aakira.napier.Napier
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/** Maps a pre-slot legacy top-level directory or file to its `<slot>/<modelId>` home. */
data class LegacyModelMigration(
    val legacyName: String,
    val slot: String,
    val modelId: String,
    /** When non-null, a loose legacy file at `<root>/<legacyName>` is moved to `<root>/<slot>/<modelId>/<targetFileName>`. */
    val targetFileName: String? = null,
)

/**
 * Generic slot-based on-disk layout for local speech models:
 * - `<root>/<slot>/<model-id>/`
 * - `<root>/<slot>/.download-enabled`
 *
 * All operations key strictly on opaque [slot] and [modelId] strings so the
 * store never assumes a specific pipeline topology.
 */
class SlotModelStore(
    val root: Path,
    private val fileSystem: FileSystem,
) {
    /** Directory holding all installed or staging models for [slot]. */
    fun slotDirectory(slot: String): Path = root / slot

    /** Installed model directory for [modelId] inside [slot]. */
    fun modelDirectory(
        slot: String,
        modelId: String,
    ): Path = root / slot / modelId

    /** Persistent opt-in marker file authorizing automatic downloads for [slot]. */
    fun downloadMarkerPath(slot: String): Path = root / slot / DOWNLOAD_ENABLED_MARKER

    /**
     * Migrates legacy top-level download markers and installed directories into
     * the slot layout without discarding existing weights, and removes retired
     * top-level directories. Safe to run repeatedly on every startup.
     */
    fun migrateLegacyLayout(
        legacyMarkers: Map<String, String>,
        legacyModels: List<LegacyModelMigration>,
        retiredTopLevelDirs: List<String>,
    ) {
        if (!fileSystem.exists(root)) return
        migrateLegacyMarkers(legacyMarkers)
        for (migration in legacyModels) {
            migrateLegacyModel(migration)
        }
        cleanupRetiredDirectories(retiredTopLevelDirs)
    }

    /**
     * Deletes inactive directories inside `<root>/<slot>/` whose name does not
     * match [activeModelId]. Hidden files (such as `.download-enabled`) and
     * in-flight transfer artifacts belonging to [activeModelId] are preserved.
     * Symbolic links are never traversed or removed.
     */
    fun pruneInactiveModels(
        slot: String,
        activeModelId: String,
    ) {
        val dir = slotDirectory(slot)
        val entries = fileSystem.listOrNull(dir) ?: return
        val activeArtifactPrefix = "$activeModelId."
        for (entry in entries) {
            val name = entry.name
            if (name == activeModelId || name.startsWith(".") || name.startsWith(activeArtifactPrefix)) continue
            val metadata = fileSystem.metadataOrNull(entry) ?: continue
            if (metadata.symlinkTarget != null) continue
            runCatching {
                fileSystem.deleteRecursively(entry)
                Napier.d("Pruned inactive speech model '$name' from slot '$slot'")
            }.onFailure {
                Napier.w("Could not prune inactive speech model '$name' from slot '$slot'", it)
            }
        }
    }

    private fun migrateLegacyMarkers(legacyMarkers: Map<String, String>) {
        for ((markerName, slot) in legacyMarkers) {
            val legacy = root / markerName
            if (!fileSystem.exists(legacy)) continue
            val target = downloadMarkerPath(slot)
            runCatching {
                fileSystem.createDirectories(target.parent!!)
                if (!fileSystem.exists(target)) {
                    fileSystem.atomicMove(legacy, target)
                } else {
                    fileSystem.delete(legacy, mustExist = false)
                }
            }.onFailure {
                Napier.w("Could not migrate legacy speech download marker '$markerName' to slot '$slot'", it)
            }
        }
    }

    private fun migrateLegacyModel(migration: LegacyModelMigration) {
        val legacyPath = root / migration.legacyName
        val metadata = fileSystem.metadataOrNull(legacyPath) ?: return
        if (metadata.symlinkTarget != null) return

        val targetDir = modelDirectory(migration.slot, migration.modelId)
        val targetFileName = migration.targetFileName
        if (targetFileName != null) {
            migrateLegacySingleFile(legacyPath, targetDir, targetFileName)
            return
        }
        if (!metadata.isDirectory) return
        runCatching {
            fileSystem.createDirectories(targetDir.parent!!)
            if (!fileSystem.exists(targetDir)) {
                fileSystem.atomicMove(legacyPath, targetDir)
                Napier.d("Adopted legacy model '${migration.legacyName}' into '${migration.slot}/${migration.modelId}'")
            }
        }.onFailure {
            Napier.w("Could not adopt legacy model '${migration.legacyName}' into '${migration.slot}/${migration.modelId}'", it)
        }
    }

    private fun migrateLegacySingleFile(
        legacyFile: Path,
        targetDir: Path,
        targetFileName: String,
    ) {
        if (fileSystem.metadataOrNull(legacyFile)?.isRegularFile != true) return
        val targetFile = targetDir / targetFileName
        runCatching {
            fileSystem.createDirectories(targetDir)
            if (!fileSystem.exists(targetFile)) {
                fileSystem.atomicMove(legacyFile, targetFile)
                Napier.d("Adopted legacy file '${legacyFile.name}' into '$targetFile'")
            }
        }.onFailure {
            Napier.w("Could not adopt legacy file '${legacyFile.name}' into '$targetFile'", it)
        }
    }

    private fun cleanupRetiredDirectories(retiredTopLevelDirs: List<String>) {
        if (retiredTopLevelDirs.isEmpty()) return
        val marker = root / RETIRED_CLEANED_MARKER
        var removedAny = false
        for (legacyName in retiredTopLevelDirs) {
            val legacyPath = root / legacyName
            val metadata = fileSystem.metadataOrNull(legacyPath) ?: continue
            if (metadata.symlinkTarget != null) continue
            runCatching {
                fileSystem.deleteRecursively(legacyPath)
                removedAny = true
                Napier.d("Removed retired speech model directory: $legacyName")
            }.onFailure {
                Napier.w("Could not remove retired speech model directory: $legacyName", it)
            }
        }
        if (removedAny || !fileSystem.exists(marker)) {
            runCatching {
                fileSystem.createDirectories(root)
                fileSystem.sink(marker).buffer().use { it.writeUtf8("ok\n") }
            }
        }
    }

    companion object {
        const val DOWNLOAD_ENABLED_MARKER = ".download-enabled"
        private const val RETIRED_CLEANED_MARKER = ".legacy-retired-cleaned"
    }
}
