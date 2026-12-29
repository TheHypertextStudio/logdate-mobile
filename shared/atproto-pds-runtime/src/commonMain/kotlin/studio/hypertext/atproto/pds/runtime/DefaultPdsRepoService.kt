package studio.hypertext.atproto.pds.runtime

import kotlinx.serialization.json.JsonObject
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.ApplyWriteOp
import studio.hypertext.atproto.pds.ApplyWriteResult
import studio.hypertext.atproto.pds.ApplyWritesRequest
import studio.hypertext.atproto.pds.ApplyWritesResponse
import studio.hypertext.atproto.pds.CommitMeta
import studio.hypertext.atproto.pds.CreateRecordRequest
import studio.hypertext.atproto.pds.DeleteRecordRequest
import studio.hypertext.atproto.pds.DeleteRecordResponse
import studio.hypertext.atproto.pds.GetRecordRequest
import studio.hypertext.atproto.pds.ListRecordsRequest
import studio.hypertext.atproto.pds.ListRecordsResponse
import studio.hypertext.atproto.pds.PdsRepoService
import studio.hypertext.atproto.pds.PutRecordRequest
import studio.hypertext.atproto.repo.InvalidSwapException
import studio.hypertext.atproto.repo.RepoCommitMeta
import studio.hypertext.atproto.repo.RepoEngine
import studio.hypertext.atproto.repo.RepoRecord
import studio.hypertext.atproto.repo.RepoRecordId
import studio.hypertext.atproto.repo.RepoRecordStore
import studio.hypertext.atproto.repo.RepoValidationStatus
import studio.hypertext.atproto.repo.RepoWriteOp
import studio.hypertext.atproto.repo.RepoWriteOpResult
import studio.hypertext.atproto.repo.RepoWriteResult
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.Tid

/**
 * Default repo service implementation backed by a [RepoRecordStore].
 *
 * When [repoRecordStore] also implements [RepoEngine], `swapCommit` preconditions are enforced
 * against the repository head and commit metadata is populated on write responses.
 *
 * When [recordValidator] is provided, `validate` flags are enforced on create, put, and
 * applyWrites requests (`false` skips validation; `true` or `null` invokes the validator).
 */
public class DefaultPdsRepoService(
    private val repoRecordStore: RepoRecordStore,
    private val recordValidator: ((collection: Nsid, record: JsonObject, validate: Boolean?) -> Result<RepoValidationStatus>)? = null,
) : PdsRepoService {
    override suspend fun getRecord(request: GetRecordRequest): Result<RepoRecord?> =
        repoRecordStore
            .getRecord(
                RepoRecordId(
                    repo = request.repo,
                    collection = request.collection,
                    recordKey = request.recordKey,
                ),
            ).mapCatching { record ->
                if (request.cid != null && record?.cid != request.cid) {
                    null
                } else {
                    record
                }
            }

    override suspend fun listRecords(request: ListRecordsRequest): Result<ListRecordsResponse> =
        repoRecordStore
            .listRecords(
                repo = request.repo,
                collection = request.collection,
                limit = request.limit,
                cursor = request.cursor,
                reverse = request.reverse,
            ).mapCatching(ListRecordsResponse::fromPage)

    override suspend fun createRecord(request: CreateRecordRequest): Result<RepoWriteResult> =
        runCatching {
            checkSwapCommit(request.repo, request.swapCommit)
            val validationStatus = validateRecord(request.collection, request.record, request.validate)
            val result =
                repoRecordStore
                    .createRecord(
                        repo = request.repo,
                        collection = request.collection,
                        value = request.record,
                        recordKey = request.recordKey,
                    ).getOrThrow()
            result.copy(
                validationStatus = validationStatus,
                commit = result.commit ?: loadCommitMeta(request.repo),
            )
        }

    override suspend fun putRecord(request: PutRecordRequest): Result<RepoWriteResult> =
        runCatching {
            checkSwapCommit(request.repo, request.swapCommit)
            val validationStatus = validateRecord(request.collection, request.record, request.validate)
            val result =
                repoRecordStore
                    .putRecord(
                        recordId =
                            RepoRecordId(
                                repo = request.repo,
                                collection = request.collection,
                                recordKey = request.recordKey,
                            ),
                        value = request.record,
                        swapRecord = request.swapRecord,
                    ).getOrThrow()
            result.copy(
                validationStatus = validationStatus,
                commit = result.commit ?: loadCommitMeta(request.repo),
            )
        }

    override suspend fun deleteRecord(request: DeleteRecordRequest): Result<Boolean> =
        runCatching {
            checkSwapCommit(request.repo, request.swapCommit)
            repoRecordStore
                .deleteRecord(
                    recordId =
                        RepoRecordId(
                            repo = request.repo,
                            collection = request.collection,
                            recordKey = request.recordKey,
                        ),
                    swapRecord = request.swapRecord,
                ).getOrThrow()
        }

    override suspend fun deleteRecordWithCommit(request: DeleteRecordRequest): Result<DeleteRecordResponse> =
        deleteRecord(request).mapCatching {
            DeleteRecordResponse(commit = loadCommitMeta(request.repo)?.toWire())
        }

    override suspend fun applyWrites(request: ApplyWritesRequest): Result<ApplyWritesResponse> =
        runCatching {
            val engine =
                repoRecordStore as? RepoEngine
                    ?: throw UnsupportedOperationException("applyWrites requires a RepoEngine-backed store")
            val ops =
                request.writes.map { write ->
                    when (write) {
                        is ApplyWriteOp.Create -> {
                            RepoWriteOp.Create(
                                collection = write.collection,
                                recordKey = write.recordKey,
                                value = write.value,
                                validationStatus = validateRecord(write.collection, write.value, request.validate),
                            )
                        }

                        is ApplyWriteOp.Update -> {
                            RepoWriteOp.Update(
                                collection = write.collection,
                                recordKey = write.recordKey,
                                value = write.value,
                                validationStatus = validateRecord(write.collection, write.value, request.validate),
                            )
                        }

                        is ApplyWriteOp.Delete -> {
                            RepoWriteOp.Delete(
                                collection = write.collection,
                                recordKey = write.recordKey,
                            )
                        }
                    }
                }
            val applied = engine.applyWrites(request.repo, ops, request.swapCommit).getOrThrow()
            ApplyWritesResponse(
                commit = applied.commit?.toWire(),
                results =
                    applied.results.map { item ->
                        when (item) {
                            is RepoWriteOpResult.Created -> {
                                ApplyWriteResult.CreateResult(item.uri, item.cid, item.validationStatus)
                            }

                            is RepoWriteOpResult.Updated -> {
                                ApplyWriteResult.UpdateResult(item.uri, item.cid, item.validationStatus)
                            }

                            RepoWriteOpResult.Deleted -> {
                                ApplyWriteResult.DeleteResult
                            }
                        }
                    },
            )
        }

    private suspend fun checkSwapCommit(
        repo: AtprotoDid,
        swapCommit: String?,
    ) {
        if (swapCommit == null) return
        val engine = repoRecordStore as? RepoEngine ?: return
        val currentCid =
            engine
                .loadHead(repo)
                .getOrThrow()
                ?.commitCid
                ?.toString()
        if (currentCid != swapCommit) {
            throw InvalidSwapException(expectedCid = currentCid, providedCid = swapCommit)
        }
    }

    private fun validateRecord(
        collection: Nsid,
        record: JsonObject,
        validate: Boolean?,
    ): RepoValidationStatus {
        if (validate == false) return RepoValidationStatus.UNKNOWN
        val validator = recordValidator ?: return RepoValidationStatus.UNKNOWN
        return validator(collection, record, validate).getOrThrow()
    }

    private suspend fun loadCommitMeta(repo: AtprotoDid): RepoCommitMeta? {
        val engine = repoRecordStore as? RepoEngine ?: return null
        val head = engine.loadHead(repo).getOrThrow() ?: return null
        return RepoCommitMeta(cid = head.commitCid, rev = Tid.fromLong(head.revision))
    }

    private fun RepoCommitMeta.toWire(): CommitMeta = CommitMeta(cid = cid, rev = rev)
}
