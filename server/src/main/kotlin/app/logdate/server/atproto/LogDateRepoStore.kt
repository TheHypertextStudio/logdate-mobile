@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto

import app.logdate.server.atproto.firehose.PublicRecordValidator
import app.logdate.server.atproto.firehose.PublicRepoPolicy
import app.logdate.server.auth.AccountRepository
import app.logdate.server.database.toJavaUUID
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.logdate.DEFAULT_CONTENT_TYPE
import app.logdate.server.logdate.DEFAULT_DURATION_MS
import app.logdate.server.logdate.ENTRY_LEXICON_NSID
import app.logdate.server.logdate.LogDateAssociation
import app.logdate.server.logdate.LogDateAssociationRef
import app.logdate.server.logdate.LogDateCollectionKind
import app.logdate.server.logdate.LogDateCollectionsRepository
import app.logdate.server.logdate.LogDateEntry
import app.logdate.server.logdate.LogDateJournal
import app.logdate.server.logdate.associationRecordKey
import app.logdate.server.logdate.deviceIdOrDefault
import app.logdate.server.logdate.entryIdFromAssociationRecordKey
import app.logdate.server.logdate.journalIdFromAssociationRecordKey
import app.logdate.server.logdate.longValue
import app.logdate.server.logdate.nullableStringValue
import app.logdate.server.logdate.requireMatchingId
import app.logdate.server.logdate.requireMatchingType
import app.logdate.server.logdate.stringValue
import app.logdate.server.logdate.toEntryRepoJson
import app.logdate.server.oauth.OAuthScopes
import app.logdate.shared.model.AccountStorageMode
import kotlinx.serialization.json.JsonObject
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DAG_CBOR_CODEC
import studio.hypertext.atproto.repo.DagCborCodec
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.InvalidSwapException
import studio.hypertext.atproto.repo.RepoApplyWritesResult
import studio.hypertext.atproto.repo.RepoBlockStore
import studio.hypertext.atproto.repo.RepoCommitChanges
import studio.hypertext.atproto.repo.RepoCommitMeta
import studio.hypertext.atproto.repo.RepoEngine
import studio.hypertext.atproto.repo.RepoExport
import studio.hypertext.atproto.repo.RepoHead
import studio.hypertext.atproto.repo.RepoListPage
import studio.hypertext.atproto.repo.RepoRecord
import studio.hypertext.atproto.repo.RepoRecordId
import studio.hypertext.atproto.repo.RepoValidationStatus
import studio.hypertext.atproto.repo.RepoWriteOp
import studio.hypertext.atproto.repo.RepoWriteOpResult
import studio.hypertext.atproto.repo.RepoWriteResult
import studio.hypertext.atproto.repo.SignedRepoCommit
import studio.hypertext.atproto.repo.UnsupportedCollectionException
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import studio.hypertext.atproto.syntax.Tid
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Multi-collection LogDate repo store backed by the shared standalone repo engine.
 *
 * LogDate collections remain the internal language of the server. This adapter translates between
 * those collection models and the canonical repo maintained behind [collectionsRepository].
 */
class LogDateRepoStore(
    private val collectionsRepository: LogDateCollectionsRepository,
    private val identityService: AtprotoIdentityService,
    private val signingKeyService: SigningKeyService,
    private val accountRepository: AccountRepository,
    private val blockStore: RepoBlockStore,
    private val publicPolicy: PublicRepoPolicy? = null,
    private val publicRecords: PublicRecordValidator? = null,
    private val clockId: Int = Random.nextInt(TID_CLOCK_ID_BOUND),
) : RepoEngine {
    init {
        require(clockId in 0 until TID_CLOCK_ID_BOUND) {
            "TID clock identifiers must be in 0..${TID_CLOCK_ID_BOUND - 1}, got $clockId"
        }
    }

    private val effectivePublicPolicy: PublicRepoPolicy = publicPolicy ?: PublicRepoPolicy()
    private val canonicalEngine =
        DefaultRepoEngine(
            blockStore = blockStore,
            signer = HostedRepoCommitSigner(accountRepository, signingKeyService),
            clockId = clockId,
        )

    suspend fun collectionsForDid(did: String): List<Nsid> {
        val parsedDid = AtprotoDid.require(did)
        val account = requireNotNull(identityService.findByDid(parsedDid.toString())) { "Unknown repo DID: $parsedDid" }
        val head = canonicalEngine.loadHead(parsedDid).getOrThrow() ?: return emptyList()
        val mstCollections = RepoCommitChanges.collectionsAt(blockStore, head.root).getOrThrow()
        val canExposeThirdParty =
            account.storageMode == AccountStorageMode.PERSONAL_SPACE_V1 && account.publicIdentityDid == parsedDid.toString()
        return mstCollections
            .filter { collection ->
                effectivePublicPolicy.isPublic(collection) ||
                    (canExposeThirdParty && !OAuthScopes.isNeverOpen(collection.value))
            }.sortedBy(Nsid::value)
    }

    override suspend fun getRecord(recordId: RepoRecordId): Result<RepoRecord?> =
        runCatching {
            requireKnownRepo(recordId.repo)
            if (recordId.collection == entryCollection) {
                entryAliasRecord(
                    repo = recordId.repo,
                    recordKey = recordId.recordKey,
                )
            } else {
                canonicalEngine.getRecord(recordId).getOrThrow()
            }
        }

    override suspend fun listRecords(
        repo: AtprotoDid,
        collection: Nsid,
        limit: Int,
        cursor: String?,
        reverse: Boolean,
    ): Result<RepoListPage> =
        runCatching {
            requireKnownRepo(repo)
            if (!isDirectMstCollection(repo, collection)) requireSupportedCollection(collection)
            if (collection == entryCollection) {
                listEntryAliasRecords(
                    repo = repo,
                    limit = limit,
                    cursor = cursor,
                    reverse = reverse,
                )
            } else {
                canonicalEngine
                    .listRecords(
                        repo = repo,
                        collection = collection,
                        limit = limit,
                        cursor = cursor,
                        reverse = reverse,
                    ).getOrThrow()
            }
        }

    override suspend fun createRecord(
        repo: AtprotoDid,
        collection: Nsid,
        value: JsonObject,
        recordKey: RecordKey?,
    ): Result<RepoWriteResult> =
        runCatching {
            if (isDirectMstCollection(repo, collection)) {
                return@runCatching createPublicRecord(repo, collection, value, recordKey)
            }
            requireJournalWritableInRepo(repo)
            val definition = requireSupportedCollection(collection)
            val userId = resolveUserId(repo)
            val resolvedRecordKey = recordKey ?: definition.generatedRecordKey(value)
            val recordId = RepoRecordId(repo = repo, collection = collection, recordKey = resolvedRecordKey)
            definition.upsert(collectionsRepository = collectionsRepository, userId = userId, recordId = recordId, value = value)
            if (collection == entryCollection) {
                requireNotNull(entryAliasRecord(repo, resolvedRecordKey)).toWriteResult()
            } else {
                persistedWrite(recordId)
            }
        }

    override suspend fun putRecord(
        recordId: RepoRecordId,
        value: JsonObject,
        swapRecord: String?,
    ): Result<RepoWriteResult> =
        runCatching {
            if (isDirectMstCollection(recordId.repo, recordId.collection)) {
                return@runCatching putPublicRecord(recordId, value, swapRecord)
            }
            requireJournalWritableInRepo(recordId.repo)
            val definition = requireSupportedCollection(recordId.collection)
            val existingCid =
                if (recordId.collection == entryCollection) {
                    entryAliasRecord(recordId.repo, recordId.recordKey)?.cid
                } else {
                    canonicalEngine.getRecord(recordId).getOrThrow()?.cid
                }
            if (swapRecord != null && existingCid != swapRecord) {
                throw InvalidSwapException(expectedCid = existingCid, providedCid = swapRecord)
            }
            definition.upsert(
                collectionsRepository = collectionsRepository,
                userId = resolveUserId(recordId.repo),
                recordId = recordId,
                value = value,
            )
            if (recordId.collection == entryCollection) {
                requireNotNull(entryAliasRecord(recordId.repo, recordId.recordKey)).toWriteResult()
            } else {
                persistedWrite(recordId)
            }
        }

    override suspend fun deleteRecord(
        recordId: RepoRecordId,
        swapRecord: String?,
    ): Result<Boolean> =
        runCatching {
            if (isDirectMstCollection(recordId.repo, recordId.collection)) {
                requirePublicRecordOwner(recordId.repo)
                return@runCatching canonicalEngine.deleteRecord(recordId, swapRecord).getOrThrow()
            }
            requireJournalWritableInRepo(recordId.repo)
            val userId = resolveUserId(recordId.repo)
            val definition = requireSupportedCollection(recordId.collection)
            val existingCid =
                if (recordId.collection == entryCollection) {
                    entryAliasRecord(recordId.repo, recordId.recordKey)?.cid
                } else {
                    canonicalEngine.getRecord(recordId).getOrThrow()?.cid
                } ?: return@runCatching false
            if (swapRecord != null && existingCid != swapRecord) {
                throw InvalidSwapException(expectedCid = existingCid, providedCid = swapRecord)
            }
            definition.delete(
                collectionsRepository = collectionsRepository,
                userId = userId,
                recordId = recordId,
            )
            true
        }

    override suspend fun loadHead(repo: AtprotoDid): Result<RepoHead?> =
        runCatching {
            requireKnownRepo(repo)
            canonicalEngine.loadHead(repo).getOrThrow()
        }

    override suspend fun listCommits(
        repo: AtprotoDid,
        limit: Int,
    ): Result<List<SignedRepoCommit>> =
        runCatching {
            requireKnownRepo(repo)
            canonicalEngine.listCommits(repo, limit).getOrThrow()
        }

    override suspend fun export(
        repo: AtprotoDid,
        since: Tid?,
    ): Result<RepoExport> =
        runCatching {
            requireKnownRepo(repo)
            canonicalEngine.export(repo, since).getOrThrow()
        }

    override suspend fun applyWrites(
        repo: AtprotoDid,
        writes: List<RepoWriteOp>,
        swapCommit: String?,
    ): Result<RepoApplyWritesResult> =
        runCatching {
            requireKnownRepo(repo)
            if (writes.isEmpty()) {
                return@runCatching emptyApplyWrites(repo, swapCommit)
            }
            if (writes.all { isDirectMstCollection(repo, it.collection) }) {
                return@runCatching applyDirectWrites(repo, writes, swapCommit)
            }
            if (writes.any { isDirectMstCollection(repo, it.collection) }) {
                throw UnsupportedOperationException("Cannot mix public and journal collections in a single applyWrites batch")
            }
            applyJournalWrites(repo, writes, swapCommit)
        }

    private suspend fun emptyApplyWrites(
        repo: AtprotoDid,
        swapCommit: String?,
    ): RepoApplyWritesResult {
        val head = canonicalEngine.loadHead(repo).getOrThrow()
        requireSwapCommit(head, swapCommit)
        return RepoApplyWritesResult(
            commit = head?.let { RepoCommitMeta(it.commitCid, Tid.fromLong(it.revision)) },
            results = emptyList(),
        )
    }

    private suspend fun applyDirectWrites(
        repo: AtprotoDid,
        writes: List<RepoWriteOp>,
        swapCommit: String?,
    ): RepoApplyWritesResult {
        requirePublicRecordOwner(repo)
        val normalized = writes.map(::validateDirectWriteOp)
        return canonicalEngine.applyWrites(repo, normalized, swapCommit).getOrThrow()
    }

    private fun validateDirectWriteOp(op: RepoWriteOp): RepoWriteOp =
        when (op) {
            is RepoWriteOp.Create -> {
                requireMatchingType(value = op.value, collection = op.collection)
                publicRecords?.validate(op.collection, op.value)
                if (op.recordKey != null) {
                    requirePublicRecordKey(op.collection, op.recordKey!!)
                } else {
                    require(op.collection != PublicRepoPolicy.PROFILE) {
                        "A profile record's key is $PROFILE_RECORD_KEY"
                    }
                }
                op
            }

            is RepoWriteOp.Update -> {
                requireMatchingType(value = op.value, collection = op.collection)
                publicRecords?.validate(op.collection, op.value)
                requirePublicRecordKey(op.collection, op.recordKey)
                op
            }

            is RepoWriteOp.Delete -> {
                op
            }
        }

    private suspend fun applyJournalWrites(
        repo: AtprotoDid,
        writes: List<RepoWriteOp>,
        swapCommit: String?,
    ): RepoApplyWritesResult {
        val currentHead = canonicalEngine.loadHead(repo).getOrThrow()
        requireSwapCommit(currentHead, swapCommit)
        requireJournalWritableInRepo(repo)
        writes.forEach { requireSupportedCollection(it.collection) }
        val results = writes.map { applyJournalWriteOp(repo, it) }
        val finalHead = canonicalEngine.loadHead(repo).getOrThrow()
        return RepoApplyWritesResult(
            commit = finalHead?.let { RepoCommitMeta(it.commitCid, Tid.fromLong(it.revision)) },
            results = results,
        )
    }

    private suspend fun applyJournalWriteOp(
        repo: AtprotoDid,
        op: RepoWriteOp,
    ): RepoWriteOpResult =
        when (op) {
            is RepoWriteOp.Create -> {
                val written = createRecord(repo, op.collection, op.value, op.recordKey).getOrThrow()
                RepoWriteOpResult.Created(written.uri, written.cid, op.validationStatus)
            }

            is RepoWriteOp.Update -> {
                val written = putRecord(RepoRecordId(repo, op.collection, op.recordKey), op.value).getOrThrow()
                RepoWriteOpResult.Updated(written.uri, written.cid, op.validationStatus)
            }

            is RepoWriteOp.Delete -> {
                deleteRecord(RepoRecordId(repo, op.collection, op.recordKey)).getOrThrow()
                RepoWriteOpResult.Deleted
            }
        }

    private fun requireSwapCommit(
        head: RepoHead?,
        swapCommit: String?,
    ) {
        if (swapCommit != null && head?.commitCid?.toString() != swapCommit) {
            throw InvalidSwapException(expectedCid = head?.commitCid?.toString(), providedCid = swapCommit)
        }
    }

    override suspend fun import(export: RepoExport): Result<RepoHead> =
        runCatching {
            requireKnownRepo(export.repo)
            RepoImportService(
                blockStore = blockStore,
                accountRepository = accountRepository,
                signingKeyService = signingKeyService,
                publicPolicy = effectivePublicPolicy,
            ).importExport(export, export.repo).getOrThrow()
        }

    private fun isPublicCollection(collection: Nsid): Boolean = publicPolicy?.isPublic(collection) == true

    private suspend fun isDirectMstCollection(
        repo: AtprotoDid,
        collection: Nsid,
    ): Boolean {
        if (isPublicCollection(collection)) return true
        if (OAuthScopes.isNeverOpen(collection.value)) return false
        val account = identityService.findByDid(repo.toString()) ?: return false
        return account.storageMode == AccountStorageMode.PERSONAL_SPACE_V1 && account.publicIdentityDid == repo.toString()
    }

    /**
     * While repositories are public, an account that keeps its journal in its personal space must not
     * get journal records in its repository: the record tree names every record, so one would keep the
     * whole repository off the stream and out of every export. The journal's home is the space.
     */
    private suspend fun requireJournalWritableInRepo(repo: AtprotoDid) {
        if (publicPolicy == null) return
        val account = identityService.findByDid(repo.toString()) ?: return
        require(account.storageMode != AccountStorageMode.PERSONAL_SPACE_V1) {
            "This account keeps its journal in its personal space, so journal records cannot be written to its repository"
        }
    }

    /**
     * Public records are written straight into the repository tree, not through the sync adapters,
     * and only for an account that keeps its journal in its personal space. A legacy account's
     * repository is erased when its journal moves, which would delete the record, and until then it
     * is never shown to anyone.
     */
    private suspend fun requirePublicRecordOwner(repo: AtprotoDid) {
        val account = requireNotNull(identityService.findByDid(repo.toString())) { "Unknown repo DID: $repo" }
        require(account.storageMode == AccountStorageMode.PERSONAL_SPACE_V1) {
            "Public records can be written once the journal has moved into its personal space"
        }
    }

    private suspend fun createPublicRecord(
        repo: AtprotoDid,
        collection: Nsid,
        value: JsonObject,
        recordKey: RecordKey?,
    ): RepoWriteResult {
        requirePublicRecordOwner(repo)
        requireMatchingType(value = value, collection = collection)
        publicRecords?.validate(collection, value)
        val resolvedKey = recordKey ?: RecordKey.require(Tid.fromInstant(Clock.System.now(), clockId).toString())
        requirePublicRecordKey(collection, resolvedKey)
        return canonicalEngine.putRecordIfAbsent(RepoRecordId(repo, collection, resolvedKey), value).getOrThrow()
    }

    private suspend fun putPublicRecord(
        recordId: RepoRecordId,
        value: JsonObject,
        swapRecord: String?,
    ): RepoWriteResult {
        requirePublicRecordOwner(recordId.repo)
        requireMatchingType(value = value, collection = recordId.collection)
        publicRecords?.validate(recordId.collection, value)
        requirePublicRecordKey(recordId.collection, recordId.recordKey)
        return canonicalEngine.putRecord(recordId, value, swapRecord).getOrThrow()
    }

    private fun requirePublicRecordKey(
        collection: Nsid,
        recordKey: RecordKey,
    ) {
        require(collection != PublicRepoPolicy.PROFILE || recordKey.toString() == PROFILE_RECORD_KEY) {
            "A profile record's key is $PROFILE_RECORD_KEY"
        }
    }

    private suspend fun resolveUserId(repo: AtprotoDid): java.util.UUID =
        requireNotNull(identityService.findByDid(repo.toString())) { "Unknown repo DID: $repo" }
            .id
            .toJavaUUID()

    private suspend fun requireKnownRepo(repo: AtprotoDid) {
        resolveUserId(repo)
    }

    private fun requireSupportedCollection(collection: Nsid): LogDateCollectionAdapter =
        supportedCollections.firstOrNull { it.nsid == collection }
            ?: throw UnsupportedCollectionException(collection.toString())

    private suspend fun persistedWrite(recordId: RepoRecordId): RepoWriteResult {
        val persisted = requireNotNull(canonicalEngine.getRecord(recordId).getOrThrow())
        return RepoWriteResult(
            uri = persisted.uri,
            cid = requireNotNull(persisted.cid),
            validationStatus = RepoValidationStatus.UNKNOWN,
        )
    }

    private suspend fun entryAliasRecord(
        repo: AtprotoDid,
        recordKey: RecordKey,
    ): RepoRecord? {
        val userId = resolveUserId(repo)
        val entry = collectionsRepository.getEntry(userId, recordKey.toString()) ?: return null
        val value = entry.toEntryRepoJson()
        return RepoRecord(
            uri = RepoRecordId(repo = repo, collection = entryCollection, recordKey = recordKey).uri,
            cid = syntheticCid(value),
            value = value,
        )
    }

    private suspend fun listEntryAliasRecords(
        repo: AtprotoDid,
        limit: Int,
        cursor: String?,
        reverse: Boolean,
    ): RepoListPage {
        val userId = resolveUserId(repo)
        val safeLimit = limit.coerceIn(1, 100)
        val sortedEntries =
            collectionsRepository
                .listEntries(userId)
                .filter { entry ->
                    cursor == null ||
                        if (reverse) {
                            entry.id < cursor
                        } else {
                            entry.id > cursor
                        }
                }.let { entries ->
                    if (reverse) {
                        entries.sortedByDescending(LogDateEntry::id)
                    } else {
                        entries.sortedBy(LogDateEntry::id)
                    }
                }
        val pageEntries = sortedEntries.take(safeLimit)
        return RepoListPage(
            records =
                pageEntries.map { entry ->
                    val value = entry.toEntryRepoJson()
                    RepoRecord(
                        uri =
                            RepoRecordId(
                                repo = repo,
                                collection = entryCollection,
                                recordKey = RecordKey.require(entry.id),
                            ).uri,
                        cid = syntheticCid(value),
                        value = value,
                    )
                },
            cursor = pageEntries.lastOrNull()?.id?.takeIf { sortedEntries.size > pageEntries.size },
        )
    }

    private fun RepoRecord.toWriteResult(): RepoWriteResult =
        RepoWriteResult(
            uri = uri,
            cid = requireNotNull(cid),
            validationStatus = RepoValidationStatus.UNKNOWN,
        )

    private fun syntheticCid(value: JsonObject): String =
        Cid
            .sha256(DAG_CBOR_CODEC, DagCborCodec.encode(value))
            .toString()

    companion object {
        private const val TID_CLOCK_ID_BOUND = 1 shl 10
        private const val PROFILE_RECORD_KEY = "self"
        val entryCollection: Nsid = ENTRY_LEXICON_NSID
        val contentCollection: Nsid = LogDateCollectionKind.ENTRY.nsid
        val journalCollection: Nsid = LogDateCollectionKind.JOURNAL.nsid
        val associationCollection: Nsid = LogDateCollectionKind.ASSOCIATION.nsid

        private val supportedCollections: List<LogDateCollectionAdapter> =
            listOf(
                ContentCollectionAdapter,
                EntryCollectionAdapter,
                JournalCollectionAdapter,
                AssociationCollectionAdapter,
            )
    }
}

private sealed class LogDateCollectionAdapter(
    val nsid: Nsid,
) {
    abstract fun generatedRecordKey(value: JsonObject): RecordKey

    abstract suspend fun hasRecords(
        userId: java.util.UUID,
        collectionsRepository: LogDateCollectionsRepository,
    ): Boolean

    abstract suspend fun upsert(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
        value: JsonObject,
    )

    abstract suspend fun delete(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
    )

    protected fun generatedRecordKey(prefix: String): RecordKey = RecordKey.require("$prefix-${Uuid.random()}")
}

private object ContentCollectionAdapter : LogDateCollectionAdapter(LogDateRepoStore.contentCollection) {
    override fun generatedRecordKey(value: JsonObject): RecordKey =
        value.stringValue("id")?.let(RecordKey::require) ?: generatedRecordKey("content")

    override suspend fun hasRecords(
        userId: java.util.UUID,
        collectionsRepository: LogDateCollectionsRepository,
    ): Boolean = collectionsRepository.listEntries(userId).isNotEmpty()

    override suspend fun upsert(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
        value: JsonObject,
    ) {
        requireMatchingType(value = value, collection = nsid)
        val existing = collectionsRepository.getEntry(userId, recordId.recordKey.toString())
        collectionsRepository.upsertEntry(
            userId = userId,
            entry =
                LogDateEntry(
                    id = requireMatchingId(recordId = recordId, value = value, fieldName = "id"),
                    type = value.stringValue("type") ?: existing?.type ?: DEFAULT_CONTENT_TYPE,
                    transcript = value.nullableStringValue("transcript"),
                    content = if (value.containsKey("content")) value.nullableStringValue("content") else existing?.content,
                    mediaUri = if (value.containsKey("mediaUri")) value.nullableStringValue("mediaUri") else existing?.mediaUri,
                    durationMs = value.longValue("durationMs") ?: existing?.durationMs ?: DEFAULT_DURATION_MS,
                    createdAt = value.longValue("createdAt") ?: existing?.createdAt ?: System.currentTimeMillis(),
                    lastUpdated = value.longValue("lastUpdated") ?: System.currentTimeMillis(),
                    version = existing?.version ?: 0L,
                    deviceId =
                        value.deviceIdOrDefault(
                            if (value.containsKey("deviceId")) {
                                null
                            } else {
                                existing?.deviceId
                            },
                        ),
                ),
        )
    }

    override suspend fun delete(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
    ) {
        collectionsRepository.deleteEntry(
            userId = userId,
            id = recordId.recordKey.toString(),
            deletedAt = System.currentTimeMillis(),
        )
    }
}

private object EntryCollectionAdapter : LogDateCollectionAdapter(LogDateRepoStore.entryCollection) {
    override fun generatedRecordKey(value: JsonObject): RecordKey =
        value.stringValue("id")?.let(RecordKey::require) ?: generatedRecordKey("entry")

    override suspend fun hasRecords(
        userId: java.util.UUID,
        collectionsRepository: LogDateCollectionsRepository,
    ): Boolean = collectionsRepository.listEntries(userId).isNotEmpty()

    override suspend fun upsert(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
        value: JsonObject,
    ) {
        requireMatchingType(value = value, collection = nsid)
        ContentCollectionAdapter.upsert(
            collectionsRepository = collectionsRepository,
            userId = userId,
            recordId = recordId.copy(collection = LogDateRepoStore.contentCollection),
            value = value,
        )
    }

    override suspend fun delete(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
    ) {
        ContentCollectionAdapter.delete(
            collectionsRepository = collectionsRepository,
            userId = userId,
            recordId = recordId.copy(collection = LogDateRepoStore.contentCollection),
        )
    }
}

private object JournalCollectionAdapter : LogDateCollectionAdapter(LogDateRepoStore.journalCollection) {
    override fun generatedRecordKey(value: JsonObject): RecordKey =
        value.stringValue("id")?.let(RecordKey::require) ?: generatedRecordKey("journal")

    override suspend fun hasRecords(
        userId: java.util.UUID,
        collectionsRepository: LogDateCollectionsRepository,
    ): Boolean = collectionsRepository.listJournals(userId).isNotEmpty()

    override suspend fun upsert(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
        value: JsonObject,
    ) {
        requireMatchingType(value = value, collection = nsid)
        val existing = collectionsRepository.getJournal(userId, recordId.recordKey.toString())
        collectionsRepository.upsertJournal(
            userId = userId,
            journal =
                LogDateJournal(
                    id = requireMatchingId(recordId = recordId, value = value, fieldName = "id"),
                    title = value.stringValue("title") ?: existing?.title.orEmpty(),
                    description = value.stringValue("description") ?: existing?.description.orEmpty(),
                    createdAt = value.longValue("createdAt") ?: existing?.createdAt ?: System.currentTimeMillis(),
                    lastUpdated = value.longValue("lastUpdated") ?: System.currentTimeMillis(),
                    version = existing?.version ?: 0L,
                    deviceId =
                        value.deviceIdOrDefault(
                            if (value.containsKey("deviceId")) {
                                null
                            } else {
                                existing?.deviceId
                            },
                        ),
                ),
        )
    }

    override suspend fun delete(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
    ) {
        collectionsRepository.deleteJournal(
            userId = userId,
            id = recordId.recordKey.toString(),
            deletedAt = System.currentTimeMillis(),
        )
    }
}

private object AssociationCollectionAdapter : LogDateCollectionAdapter(LogDateRepoStore.associationCollection) {
    override fun generatedRecordKey(value: JsonObject): RecordKey = associationRecordKey(value)

    override suspend fun hasRecords(
        userId: java.util.UUID,
        collectionsRepository: LogDateCollectionsRepository,
    ): Boolean = collectionsRepository.listAssociations(userId).isNotEmpty()

    override suspend fun upsert(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
        value: JsonObject,
    ) {
        requireMatchingType(value = value, collection = nsid)
        val journalId = value.stringValue("journalId") ?: journalIdFromAssociationRecordKey(recordId.recordKey)
        val entryId = value.stringValue("contentId") ?: entryIdFromAssociationRecordKey(recordId.recordKey)
        require(associationRecordKey(journalId, entryId) == recordId.recordKey) {
            "Association record key must match journalId/contentId"
        }
        val existing =
            collectionsRepository.listAssociations(userId).firstOrNull {
                it.journalId == journalId && it.entryId == entryId
            }
        collectionsRepository.upsertAssociations(
            userId = userId,
            associations =
                listOf(
                    LogDateAssociation(
                        journalId = journalId,
                        entryId = entryId,
                        createdAt = value.longValue("createdAt") ?: existing?.createdAt ?: System.currentTimeMillis(),
                        version = existing?.version ?: 0L,
                        deviceId =
                            value.deviceIdOrDefault(
                                if (value.containsKey("deviceId")) {
                                    null
                                } else {
                                    existing?.deviceId
                                },
                            ),
                    ),
                ),
        )
    }

    override suspend fun delete(
        collectionsRepository: LogDateCollectionsRepository,
        userId: java.util.UUID,
        recordId: RepoRecordId,
    ) {
        collectionsRepository.deleteAssociations(
            userId = userId,
            associations =
                listOf(
                    LogDateAssociationRef(
                        journalId = journalIdFromAssociationRecordKey(recordId.recordKey),
                        entryId = entryIdFromAssociationRecordKey(recordId.recordKey),
                    ),
                ),
            deletedAt = System.currentTimeMillis(),
        )
    }
}
