package app.logdate.client.domain.restore

import app.logdate.client.domain.export.ExportFileStructure
import app.logdate.client.domain.export.ExportSchemaVersion
import app.logdate.client.domain.export.archive.ArchiveJson
import app.logdate.client.domain.export.archive.ArchiveLayout
import app.logdate.client.domain.export.archive.ArchiveManifest
import app.logdate.client.domain.export.archive.ArchiveRole
import app.logdate.client.domain.restore.archive3.NativeArchive3Bundle
import app.logdate.client.domain.restore.archive3.NativeArchive3Schemas
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.Buffer
import okio.Source

sealed interface RestoreArchiveBundle {
    val root: String

    data class V1(
        override val root: String,
        val bundle: RestoreBundle,
    ) : RestoreArchiveBundle

    data class V2(
        override val root: String,
        val bundle: V2RestoreBundle,
    ) : RestoreArchiveBundle

    /**
     * A native 3.x archive, such as a Mac or iPhone export, admitted against its pinned schemas and
     * checksums. [restorable] is its projection onto the 2.x records restore applies.
     */
    data class V3(
        override val root: String,
        val schemaVersion: ExportSchemaVersion,
        val restorable: V2RestoreBundle,
    ) : RestoreArchiveBundle
}

/** Shared format detection and file routing for every platform ZIP implementation. */
object RestoreArchiveReader {
    private const val MACOS_RESOURCE_FORKS = "__MACOSX/"
    private const val FINDER_METADATA = ".DS_Store"
    private const val APPLE_DOUBLE_PREFIX = "._"

    /** Whether restore can read an archive that declares [version]: every 1.x and 2.x, and the pinned native 3.x versions. */
    fun canRestore(version: ExportSchemaVersion): Boolean =
        when (version.major) {
            ExportSchemaVersion.V1_0.major, ExportSchemaVersion.V2_0.major -> true
            NATIVE_MAJOR -> NativeArchive3Schemas.forVersion(version.toString()) != null
            else -> false
        }

    fun previewJson(
        entryNames: Iterable<String>,
        readText: (String) -> String?,
    ): String? {
        val names = entryNames.toList()
        val v2Root = ArchiveRoot.find(names, ArchiveLayout.MANIFEST.value)
        if (v2Root != null) return readText(v2Root + ArchiveLayout.MANIFEST.value)
        val v1Root = ArchiveRoot.find(names, ExportFileStructure.METADATA_FILE) ?: return null
        return readText(v1Root + ExportFileStructure.METADATA_FILE)
    }

    /** Compatibility for callers already holding exact UTF-8 documents; ZIP readers use [readBytes]. */
    fun read(
        entryNames: Iterable<String>,
        readText: (String) -> String?,
    ): RestoreArchiveBundle = readBytes(entryNames) { readText(it)?.encodeToByteArray() }

    /** Reads the original uncompressed entry bytes before decoding text. */
    fun readBytes(
        entryNames: Iterable<String>,
        readEntry: (String) -> ByteArray?,
    ): RestoreArchiveBundle = read(entryNames, readEntry) { name -> readEntry(name)?.let { Buffer().write(it) } }

    /**
     * Reads documents through [readEntry] and streams originals through [openEntry], so a native 3.x
     * archive's media is hashed without holding a whole file in memory. The caller closes nothing:
     * every opened source is closed here.
     */
    fun read(
        entryNames: Iterable<String>,
        readEntry: (String) -> ByteArray?,
        openEntry: (String) -> Source?,
    ): RestoreArchiveBundle {
        val names = entryNames.toList()
        require(names.filterNot { it.endsWith('/') }.distinct().size == names.count { !it.endsWith('/') }) {
            "Repeated archive entry name"
        }
        val v2Root = ArchiveRoot.find(names, ArchiveLayout.MANIFEST.value)
        if (v2Root != null) {
            requireCanonicalV2EntryNames(names)
            val manifest =
                requireNotNull(readEntry(v2Root + ArchiveLayout.MANIFEST.value)) { "Missing archive manifest" }
            if (declaredMajor(manifest) == NATIVE_MAJOR) return readV3(v2Root, names, openEntry)
            return readV2(v2Root) { if (it == v2Root + ArchiveLayout.MANIFEST.value) manifest else readEntry(it) }
        }
        val v1Root =
            ArchiveRoot.find(names, ExportFileStructure.METADATA_FILE)
                ?: throw IllegalArgumentException("Archive has no LogDate manifest or metadata")
        return readV1(v1Root) { readEntry(it)?.archiveText() }
    }

    private fun requireCanonicalV2EntryNames(names: List<String>) {
        val identities = mutableSetOf<String>()
        for (name in names) {
            val identity = name.removeSuffix("/")
            require(
                identity.isNotEmpty() &&
                    !identity.startsWith('/') &&
                    '\\' !in identity &&
                    identity.none { it.isISOControl() || it in ":*?\"<>|" } &&
                    identity.split('/').all {
                        it.isNotEmpty() && it != "." && it != ".." && !it.endsWith('.') && !it.endsWith(' ')
                    },
            ) {
                "Noncanonical V2 archive entry name"
            }
            require(identities.add(identity)) { "Ambiguous V2 archive entry name" }
        }
    }

    /** The major version a `manifest.json` declares, or null when it declares none this reader understands. */
    private fun declaredMajor(manifest: ByteArray): Int? {
        val document =
            runCatching { Json.parseToJsonElement(manifest.archiveText()) }.getOrNull() as? JsonObject ?: return null
        val version = (document["schemaVersion"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return version.substringBefore('.').toIntOrNull()
    }

    /**
     * Admits a native 3.x archive through [NativeArchive3Bundle.read], which checks every file against
     * `SHA256SUMS` and the pinned schemas. Finder's `__MACOSX` forks, `.DS_Store` files and the `._`
     * AppleDouble files a Mac leaves on other drives are not part of the archive and are left out;
     * anything else that is not declared fails admission. Native archive paths never start with `._`.
     */
    private fun readV3(
        root: String,
        names: List<String>,
        openEntry: (String) -> Source?,
    ): RestoreArchiveBundle.V3 {
        val resources =
            names
                .filterNot {
                    it.endsWith('/') || it.startsWith(MACOS_RESOURCE_FORKS) ||
                        it.substringAfterLast('/').isFinderMetadata()
                }.map { name ->
                    require(name.startsWith(root)) { "Native archive file outside its folder" }
                    name.removePrefix(root)
                }
        return try {
            val bundle =
                NativeArchive3Bundle
                    .read(
                        resources,
                        { path -> requireNotNull(openEntry(root + path)) { "Missing native archive file" } },
                    )
            RestoreArchiveBundle.V3(root, ExportSchemaVersion.parse(bundle.schemaVersion), bundle.toRestorableV2())
        } catch (failure: RuntimeException) {
            // Admission and projection fail with whatever the JSON walk hit first; every one means a bad archive.
            if (failure is IllegalArgumentException) throw failure
            throw IllegalArgumentException("Invalid native archive", failure)
        }
    }

    private fun String.isFinderMetadata(): Boolean = this == FINDER_METADATA || startsWith(APPLE_DOUBLE_PREFIX)

    private fun readV2(
        root: String,
        readEntry: (String) -> ByteArray?,
    ): RestoreArchiveBundle.V2 {
        val manifestBytes =
            requireNotNull(readEntry(root + ArchiveLayout.MANIFEST.value)) { "Missing archive manifest" }
        val manifestJson = manifestBytes.archiveText()
        ArchiveJsonKeyValidation.requireUnique(manifestJson)
        val manifest = ArchiveJson.document.decodeFromString(ArchiveManifest.serializer(), manifestJson)
        val rawContents =
            manifest.contents.associate { content ->
                val bytes =
                    readEntry(root + content.path.value)
                        ?: if (content.role == ArchiveRole.CHECKSUMS) {
                            throw IllegalArgumentException("Missing archive checksum manifest")
                        } else {
                            throw IllegalStateException("Missing required file: ${root + content.path.value}")
                        }
                content.role to bytes
            }
        val integrity = ArchiveIntegrityAdmission.admit(manifestBytes, manifest, rawContents)

        fun role(role: ArchiveRole): String? = rawContents[role]?.archiveText()
        return RestoreArchiveBundle.V2(
            root,
            V2RestoreBundle(
                manifestJson = manifestJson,
                journalsJson = role(ArchiveRole.JOURNALS),
                notesJson = role(ArchiveRole.NOTES),
                draftsJson = role(ArchiveRole.DRAFTS),
                profileJson = role(ArchiveRole.PROFILE),
                placesJson = role(ArchiveRole.PLACES),
                locationHistoryJsonLines = role(ArchiveRole.LOCATION_HISTORY),
                mediaInventoryJson = role(ArchiveRole.MEDIA_INVENTORY),
                mediaIntegrity = integrity,
            ),
        )
    }

    private fun readV1(
        root: String,
        readText: (String) -> String?,
    ): RestoreArchiveBundle.V1 =
        RestoreArchiveBundle.V1(
            root,
            RestoreBundle(
                metadataJson = required(readText, root + ExportFileStructure.METADATA_FILE),
                journalsJson = required(readText, root + ExportFileStructure.JOURNALS_FILE),
                notesJson = required(readText, root + ExportFileStructure.NOTES_FILE),
                journalNotesJson = required(readText, root + ExportFileStructure.JOURNAL_NOTES_FILE),
                draftsJson = required(readText, root + ExportFileStructure.DRAFTS_FILE),
                profileJson = readText(root + ExportFileStructure.PROFILE_FILE),
                placesJson = readText(root + ExportFileStructure.PLACES_FILE),
                locationHistoryJson = readText(root + ExportFileStructure.LOCATION_HISTORY_FILE),
                mediaManifestJson = readText(root + ExportFileStructure.MEDIA_MANIFEST_FILE),
            ),
        )

    private fun required(
        readText: (String) -> String?,
        path: String,
    ): String = readText(path) ?: throw IllegalStateException("Missing required file: $path")
}

private const val NATIVE_MAJOR = 3
