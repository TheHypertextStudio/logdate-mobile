package app.logdate.server.atproto

import app.logdate.server.atproto.firehose.PublicRepoPolicy
import app.logdate.server.auth.AccountRepository
import app.logdate.server.identity.SigningKeyService
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.repo.CarCodec
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DAG_CBOR_CODEC
import studio.hypertext.atproto.repo.DagCborCodec
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.RAW_CODEC
import studio.hypertext.atproto.repo.RepoBlock
import studio.hypertext.atproto.repo.RepoBlockStore
import studio.hypertext.atproto.repo.RepoCommitSigner
import studio.hypertext.atproto.repo.RepoExport
import studio.hypertext.atproto.repo.RepoHead
import studio.hypertext.atproto.repo.RepoRecordId
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import studio.hypertext.atproto.syntax.Tid
import java.util.Base64

/**
 * Validates and imports CAR v1 repositories for standard `com.atproto.repo.importRepo`.
 *
 * Kept separate from [LogDateRepoStore] so import verification, private-collection rejection,
 * and blob scanning can be composed cleanly without conflicting with ongoing PDS repo work.
 *
 * Integration hook: `LogDateRepoStore.import(export)` can delegate directly to
 * `repoImportService.importExport(export)` on merge.
 */
class RepoImportService(
    private val blockStore: RepoBlockStore,
    private val signer: RepoCommitSigner,
    private val publicPolicy: PublicRepoPolicy = PublicRepoPolicy(),
    private val maxCarBytes: Int = DEFAULT_MAX_CAR_BYTES,
) {
    constructor(
        blockStore: RepoBlockStore,
        accountRepository: AccountRepository,
        signingKeyService: SigningKeyService,
        publicPolicy: PublicRepoPolicy = PublicRepoPolicy(),
        maxCarBytes: Int = DEFAULT_MAX_CAR_BYTES,
    ) : this(
        blockStore = blockStore,
        signer = HostedRepoCommitSigner(accountRepository, signingKeyService),
        publicPolicy = publicPolicy,
        maxCarBytes = maxCarBytes,
    )

    data class ReferencedBlob(
        val cid: Cid,
        val recordUri: String,
    )

    data class RepoStatusCounts(
        val repoCommit: String? = null,
        val repoRev: String? = null,
        val repoBlocks: Int = 0,
        val indexedRecords: Int = 0,
        val collectionCounts: Map<String, Int> = emptyMap(),
    )

    private data class MstWalkResult(
        val entries: List<Triple<Nsid, RecordKey, Cid>>,
        val nodeCount: Int,
    )

    fun withSigner(overrideSigner: RepoCommitSigner): RepoImportService =
        RepoImportService(
            blockStore = blockStore,
            signer = overrideSigner,
            publicPolicy = publicPolicy,
            maxCarBytes = maxCarBytes,
        )

    suspend fun importCar(
        expectedRepo: AtprotoDid,
        carBytes: ByteArray,
    ): Result<RepoHead> =
        runCatching {
            require(carBytes.isNotEmpty()) { "CAR payload must not be empty" }
            require(carBytes.size <= maxCarBytes) { "CAR payload exceeds maximum allowed size ($maxCarBytes bytes)" }

            val archive = CarCodec.readCar(carBytes)
            require(archive.roots.size == 1) { "CAR archive must declare exactly one root CID" }
            val uniqueBlocks = LinkedHashMap<Cid, RepoBlock>(archive.blocks.size)
            for (block in archive.blocks) {
                require(matchesCid(block.cid, block.bytes)) { "Block ${block.cid} does not hash to its CID" }
                val existing = uniqueBlocks.put(block.cid, block)
                if (existing != null) {
                    require(existing.bytes.contentEquals(block.bytes)) {
                        "CAR archive contains conflicting blocks for CID ${block.cid}"
                    }
                }
            }

            val export = CarCodec.read(carBytes)
            require(export.head.commitCid == archive.roots.single()) {
                "CAR root CID does not match the imported head commit"
            }
            importExport(export, expectedRepo, uniqueBlocks).getOrThrow()
        }

    suspend fun importExport(
        export: RepoExport,
        expectedRepo: AtprotoDid = export.repo,
        preverifiedBlocks: Map<Cid, RepoBlock>? = null,
    ): Result<RepoHead> =
        runCatching {
            require(export.repo == expectedRepo && export.head.repo == expectedRepo) {
                "Imported repo belongs to ${export.repo}, not $expectedRepo"
            }
            require(export.commits.all { it.commit.repo == expectedRepo }) {
                "Imported commit history contains commits for another DID"
            }
            val blockLookup =
                preverifiedBlocks ?: buildMap(export.blocks.size) {
                    for (block in export.blocks) {
                        require(matchesCid(block.cid, block.bytes)) { "Block ${block.cid} does not hash to its CID" }
                        val existing = put(block.cid, block)
                        if (existing != null) {
                            require(existing.bytes.contentEquals(block.bytes)) {
                                "Export contains conflicting blocks for CID ${block.cid}"
                            }
                        }
                    }
                }
            val walked = walkMst(export.head.root) { cid -> blockLookup[cid] ?: blockStore.readBlock(cid).getOrThrow() }
            // Reject private LogDate journal collections from public repo imports before persisting anything.
            for ((collection, _, _) in walked.entries) {
                require(isAllowedImportedCollection(collection)) {
                    "Collection $collection holds private LogDate data and cannot be imported into a public repo"
                }
            }

            val canonicalEngine = DefaultRepoEngine(blockStore = blockStore, signer = signer)
            canonicalEngine.import(export).getOrThrow()
        }

    suspend fun referencedBlobs(repo: AtprotoDid): List<ReferencedBlob> {
        val head = blockStore.readHead(repo).getOrThrow() ?: return emptyList()
        val walked = walkMst(head.root) { cid -> blockStore.readBlock(cid).getOrThrow() }
        val results = linkedMapOf<Cid, ReferencedBlob>()
        for ((collection, recordKey, leafCid) in walked.entries) {
            val block = blockStore.readBlock(leafCid).getOrThrow() ?: continue
            val record = runCatching { DagCborCodec.decode(block.bytes) }.getOrNull() ?: continue
            val recordUri = RepoRecordId(repo, collection, recordKey).uri.toString()
            collectBlobCids(record).forEach { cid ->
                results.putIfAbsent(cid, ReferencedBlob(cid = cid, recordUri = recordUri))
            }
        }
        return results.values.toList()
    }

    suspend fun statusCounts(repo: AtprotoDid): RepoStatusCounts {
        val head = blockStore.readHead(repo).getOrThrow() ?: return RepoStatusCounts()
        val walked = walkMst(head.root) { cid -> blockStore.readBlock(cid).getOrThrow() }
        val distinctRecords =
            walked.entries
                .map { it.third }
                .distinct()
                .size
        return RepoStatusCounts(
            repoCommit = head.commitCid.toString(),
            repoRev = Tid.fromLong(head.revision).toString(),
            repoBlocks = 1 + walked.nodeCount + distinctRecords,
            indexedRecords = walked.entries.size,
            collectionCounts = walked.entries.groupingBy { it.first.value }.eachCount(),
        )
    }

    private suspend fun walkMst(
        rootCid: Cid,
        readBlock: suspend (Cid) -> RepoBlock?,
    ): MstWalkResult {
        val entries = mutableListOf<Triple<Nsid, RecordKey, Cid>>()
        val visited = mutableSetOf<Cid>()
        var nodeCount = 0

        suspend fun visit(nodeCid: Cid) {
            require(visited.add(nodeCid)) { "Cycle detected in MST at block $nodeCid" }
            val block = requireNotNull(readBlock(nodeCid)) { "Missing MST block $nodeCid" }
            nodeCount += 1
            val node = DagCborCodec.decode(block.bytes).jsonObject
            decodeLink(node["l"])?.let { visit(it) }
            val encodedEntries = node.getValue("e").jsonArray
            var lastKey = ""
            for (encodedEntry in encodedEntries) {
                val entry = encodedEntry.jsonObject
                val prefixLength = entry.getValue("p").jsonPrimitive.int
                val suffixBytes = requireNotNull(decodeBytes(entry["k"])) { "MST key suffix must be bytes" }
                val key = lastKey.take(prefixLength) + suffixBytes.decodeToString()
                lastKey = key
                val parts = key.split('/', limit = 2)
                require(parts.size == 2) { "Invalid MST storage key: $key" }
                val collection = Nsid.require(parts[0])
                val recordKey = RecordKey.require(parts[1])
                val valueCid = requireNotNull(decodeLink(entry["v"])) { "MST leaf value must be a CID link" }
                entries += Triple(collection, recordKey, valueCid)
                decodeLink(entry["t"])?.let { visit(it) }
            }
        }

        visit(rootCid)
        return MstWalkResult(entries = entries, nodeCount = nodeCount)
    }

    private fun isAllowedImportedCollection(collection: Nsid): Boolean {
        if (PRIVATE_COLLECTION_PREFIXES.any { collection.value.startsWith(it) }) {
            return publicPolicy.isPublic(collection)
        }
        return true
    }

    companion object {
        const val DEFAULT_MAX_CAR_BYTES: Int = 50 * 1024 * 1024

        private val PRIVATE_COLLECTION_PREFIXES: List<String> =
            listOf(
                "studio.hypertext.logdate.",
                "app.logdate.space.",
                "app.logdate.",
            )

        private fun matchesCid(
            cid: Cid,
            bytes: ByteArray,
        ): Boolean {
            val raw = runCatching { cid.toBytes() }.getOrNull() ?: return false
            if (raw.size < 2) return false
            val codec = raw[1].toInt() and 0xff
            if (codec != DAG_CBOR_CODEC && codec != RAW_CODEC) return false
            return Cid.sha256(codec, bytes) == cid
        }

        private fun decodeLink(element: JsonElement?): Cid? {
            val obj = element as? JsonObject ?: return null
            if (obj.size != 1) return null
            val raw = obj["\$link"]?.jsonPrimitive?.contentOrNull ?: return null
            return Cid.parse(raw).getOrNull()
        }

        private fun decodeBytes(element: JsonElement?): ByteArray? {
            val obj = element as? JsonObject ?: return null
            if (obj.size != 1) return null
            val encoded = obj["\$bytes"]?.jsonPrimitive?.contentOrNull ?: return null
            val padded =
                when (encoded.length % 4) {
                    0 -> encoded
                    2 -> "$encoded=="
                    3 -> "$encoded="
                    else -> return null
                }
            return runCatching { Base64.getDecoder().decode(padded) }.getOrNull()
        }

        internal fun collectBlobCids(element: JsonElement): Set<Cid> {
            val found = linkedSetOf<Cid>()

            fun walk(node: JsonElement) {
                when (node) {
                    is JsonObject -> {
                        val isBlob = node["\$type"]?.jsonPrimitive?.contentOrNull == "blob"
                        if (isBlob) {
                            val link = decodeLink(node["ref"])
                            if (link != null) {
                                found += link
                                return
                            }
                        }
                        node.values.forEach(::walk)
                    }

                    is JsonArray -> {
                        node.forEach(::walk)
                    }

                    else -> {}
                }
            }

            walk(element)
            return found
        }
    }
}
