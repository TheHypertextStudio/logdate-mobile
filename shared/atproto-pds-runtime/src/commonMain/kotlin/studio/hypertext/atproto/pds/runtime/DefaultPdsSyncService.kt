package studio.hypertext.atproto.pds.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.atproto.pds.GetBlocksRequest
import studio.hypertext.atproto.pds.GetLatestCommitRequest
import studio.hypertext.atproto.pds.GetLatestCommitResponse
import studio.hypertext.atproto.pds.GetRepoRequest
import studio.hypertext.atproto.pds.GetRepoStatusRequest
import studio.hypertext.atproto.pds.GetRepoStatusResponse
import studio.hypertext.atproto.pds.ListBlobsRequest
import studio.hypertext.atproto.pds.ListBlobsResponse
import studio.hypertext.atproto.pds.PdsSyncService
import studio.hypertext.atproto.pds.RepoExportResponse
import studio.hypertext.atproto.repo.CarCodec
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DagCborCodec
import studio.hypertext.atproto.repo.RepoBlock
import studio.hypertext.atproto.repo.RepoBlockStore
import studio.hypertext.atproto.repo.RepoCommitChanges
import studio.hypertext.atproto.repo.RepoEngine
import studio.hypertext.atproto.syntax.Tid

/**
 * Default sync/export service implementation backed by a [RepoEngine].
 */
public class DefaultPdsSyncService(
    private val repoEngine: RepoEngine,
    private val blockStore: RepoBlockStore? = null,
) : PdsSyncService {
    override suspend fun getRepo(request: GetRepoRequest): Result<RepoExportResponse?> =
        repoEngine.export(request.did, request.since).mapCatching { export ->
            RepoExportResponse(
                contentType = CAR_CONTENT_TYPE,
                bytes = CarCodec.write(export),
            )
        }

    override suspend fun getLatestCommit(request: GetLatestCommitRequest): Result<GetLatestCommitResponse?> =
        repoEngine.loadHead(request.did).mapCatching { head ->
            head?.let {
                GetLatestCommitResponse(
                    cid = it.commitCid,
                    rev = Tid.fromLong(it.revision),
                )
            }
        }

    override suspend fun getRepoStatus(request: GetRepoStatusRequest): Result<GetRepoStatusResponse?> =
        repoEngine.loadHead(request.did).mapCatching { head ->
            head?.let {
                GetRepoStatusResponse(
                    did = request.did,
                    active = true,
                    rev = Tid.fromLong(it.revision),
                )
            }
        }

    override suspend fun listBlobs(request: ListBlobsRequest): Result<ListBlobsResponse> =
        runCatching {
            val head = repoEngine.loadHead(request.did).getOrThrow() ?: return@runCatching ListBlobsResponse(cids = emptyList())
            val export = repoEngine.export(request.did, request.since).getOrThrow()
            val blocksByCid = export.blocks.associateBy(RepoBlock::cid)
            val recordCids =
                if (request.since == null && blockStore != null) {
                    RepoCommitChanges
                        .entriesAt(blockStore, head.root)
                        .getOrThrow()
                        .map { it.cid }
                } else {
                    val commitCids = export.commits.mapTo(hashSetOf()) { it.cid }
                    export.blocks
                        .filterNot { it.cid in commitCids }
                        .map { it.cid }
                }
            val found = linkedSetOf<Cid>()
            recordCids.forEach { cid ->
                val block = blocksByCid[cid] ?: blockStore?.readBlock(cid)?.getOrThrow() ?: return@forEach
                val decoded = runCatching { DagCborCodec.decode(block.bytes) }.getOrNull() ?: return@forEach
                collectBlobCids(decoded, found)
            }
            val safeLimit = request.limit.coerceIn(1, MAX_LIST_BLOBS_LIMIT)
            val cursor = request.cursor
            val sorted =
                found
                    .map(Cid::toString)
                    .sorted()
                    .filter { cursor == null || it > cursor }
            val page = sorted.take(safeLimit)
            ListBlobsResponse(
                cursor = page.lastOrNull()?.takeIf { sorted.size > page.size },
                cids = page.map(Cid::require),
            )
        }

    override suspend fun getBlocks(request: GetBlocksRequest): Result<RepoExportResponse?> =
        runCatching {
            val head = repoEngine.loadHead(request.did).getOrThrow() ?: return@runCatching null
            val requested = request.cids.distinct()
            val blocks =
                if (blockStore != null) {
                    blockStore.readBlocks(requested).getOrThrow().filterNotNull()
                } else {
                    val wanted = requested.toSet()
                    repoEngine
                        .export(request.did)
                        .getOrThrow()
                        .blocks
                        .filter { it.cid in wanted }
                }
            if (blocks.isEmpty()) return@runCatching null
            RepoExportResponse(
                contentType = CAR_CONTENT_TYPE,
                bytes = CarCodec.writeCar(roots = listOf(head.commitCid), blocks = blocks),
            )
        }

    private fun collectBlobCids(
        element: JsonElement,
        into: MutableSet<Cid>,
    ) {
        when (element) {
            is JsonObject -> {
                val link = (element["ref"] as? JsonObject)?.get("\$link") as? JsonPrimitive
                if (element["\$type"]?.jsonPrimitive?.content == "blob" && link != null) {
                    Cid.parse(link.content).getOrNull()?.let(into::add)
                }
                element.values.forEach { collectBlobCids(it, into) }
            }

            is JsonArray -> {
                element.forEach { collectBlobCids(it, into) }
            }

            is JsonPrimitive -> {}
        }
    }

    public companion object {
        /**
         * Standard CAR content type for repository exports.
         */
        public const val CAR_CONTENT_TYPE: String = "application/vnd.ipld.car"

        private const val MAX_LIST_BLOBS_LIMIT: Int = 1_000
    }
}
