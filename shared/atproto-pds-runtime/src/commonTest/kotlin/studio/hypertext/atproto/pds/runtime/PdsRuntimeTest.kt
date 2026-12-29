package studio.hypertext.atproto.pds.runtime

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.ApplyWriteOp
import studio.hypertext.atproto.pds.ApplyWriteResult
import studio.hypertext.atproto.pds.ApplyWritesRequest
import studio.hypertext.atproto.pds.AuthorizationServerMetadata
import studio.hypertext.atproto.pds.BlobDownload
import studio.hypertext.atproto.pds.BlobRef
import studio.hypertext.atproto.pds.CidLink
import studio.hypertext.atproto.pds.CreateRecordRequest
import studio.hypertext.atproto.pds.DeleteRecordRequest
import studio.hypertext.atproto.pds.DescribeServerResponse
import studio.hypertext.atproto.pds.GetBlobRequest
import studio.hypertext.atproto.pds.GetBlocksRequest
import studio.hypertext.atproto.pds.GetLatestCommitRequest
import studio.hypertext.atproto.pds.GetRecordRequest
import studio.hypertext.atproto.pds.GetRepoRequest
import studio.hypertext.atproto.pds.GetRepoStatusRequest
import studio.hypertext.atproto.pds.ListBlobsRequest
import studio.hypertext.atproto.pds.ListRecordsRequest
import studio.hypertext.atproto.pds.ProtectedResourceMetadata
import studio.hypertext.atproto.pds.PutRecordRequest
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.repo.CarCodec
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.InMemoryRepoBlockStore
import studio.hypertext.atproto.repo.InvalidSwapException
import studio.hypertext.atproto.repo.RepoRecordId
import studio.hypertext.atproto.repo.RepoValidationStatus
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import studio.hypertext.atproto.syntax.Tid
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for the core Personal Data Server (PDS) runtime services.
 *
 * This test suite exercises the primary components responsible for PDS operation:
 * - [StaticPdsDiscoveryService]: Delivery of OAuth and server discovery metadata.
 * - [DefaultPdsRepoService]: Management of repository data through high-level XRPC-like interfaces.
 * - [DefaultPdsBlobService]: Handling of binary content (blobs) with persistence.
 * - [DefaultPdsSyncService]: Facilitating repository synchronization via CAR file exports
 *   and commit status reporting.
 */
class PdsRuntimeTest {
    private val repo = AtprotoDid.require("did:plc:ewvi7nxzyoun6zhxrhs64oiz")
    private val collection = Nsid.require("studio.hypertext.logdate.content")
    private val recordKey = RecordKey.require("entry-1")

    @Test
    fun `static discovery service returns configured metadata`() {
        val authorization =
            AuthorizationServerMetadata(
                issuer = "https://logdate.app",
                authorization_endpoint = "https://logdate.app/oauth/authorize",
                token_endpoint = "https://logdate.app/oauth/token",
                pushed_authorization_request_endpoint = "https://logdate.app/oauth/par",
                revocation_endpoint = "https://logdate.app/oauth/revoke",
                jwks_uri = "https://logdate.app/oauth/jwks",
                response_types_supported = listOf("code"),
                grant_types_supported = listOf("authorization_code"),
                code_challenge_methods_supported = listOf("S256"),
                token_endpoint_auth_methods_supported = listOf("none", "private_key_jwt"),
                token_endpoint_auth_signing_alg_values_supported = listOf("ES256"),
                dpop_signing_alg_values_supported = listOf("ES256"),
                scopes_supported = listOf("atproto"),
                authorization_response_iss_parameter_supported = true,
                require_pushed_authorization_requests = true,
                client_id_metadata_document_supported = true,
            )
        val protected = ProtectedResourceMetadata(resource = "https://logdate.app", authorization_servers = listOf("https://logdate.app"))
        val describe = DescribeServerResponse("did:web:logdate.app", listOf("logdate.app"), false, false)

        val service = StaticPdsDiscoveryService(authorization, protected, describe)

        assertEquals(authorization, service.authorizationServerMetadata())
        assertEquals(protected, service.protectedResourceMetadata())
        assertEquals(describe, service.describeServer())
    }

    @Test
    fun `default repo service proxies repo reads writes and cid constraints`() =
        kotlinx.coroutines.test.runTest {
            val repoStore = DefaultRepoEngine(InMemoryRepoBlockStore())
            val service = DefaultPdsRepoService(repoStore)
            val record =
                buildJsonObject {
                    put("\$type", collection.toString())
                    put("content", "hello")
                }

            val created =
                service
                    .createRecord(
                        CreateRecordRequest(
                            repo = repo,
                            collection = collection,
                            record = record,
                            recordKey = recordKey,
                        ),
                    ).getOrThrow()
            val fetched =
                service
                    .getRecord(
                        GetRecordRequest(
                            repo = repo,
                            collection = collection,
                            recordKey = recordKey,
                            cid = created.cid,
                        ),
                    ).getOrThrow()
            val cidMismatch =
                service
                    .getRecord(
                        GetRecordRequest(
                            repo = repo,
                            collection = collection,
                            recordKey = recordKey,
                            cid = "bafy-other",
                        ),
                    ).getOrThrow()
            val listed = service.listRecords(ListRecordsRequest(repo = repo, collection = collection)).getOrThrow()
            val updated =
                service
                    .putRecord(
                        PutRecordRequest(
                            repo = repo,
                            collection = collection,
                            recordKey = recordKey,
                            record =
                                buildJsonObject {
                                    put("\$type", collection.toString())
                                    put("content", "updated")
                                },
                            swapRecord = created.cid,
                        ),
                    ).getOrThrow()
            val deleted =
                service
                    .deleteRecord(
                        DeleteRecordRequest(
                            repo = repo,
                            collection = collection,
                            recordKey = recordKey,
                            swapRecord = updated.cid,
                        ),
                    ).getOrThrow()
            val afterDelete =
                repoStore
                    .getRecord(
                        RepoRecordId(
                            repo = repo,
                            collection = collection,
                            recordKey = recordKey,
                        ),
                    ).getOrThrow()

            assertNotNull(fetched)
            assertNull(cidMismatch)
            assertEquals(listOf(created.cid), listed.records.mapNotNull { it.cid })
            assertTrue(deleted)
            assertNull(afterDelete)
        }

    @Test
    fun `default blob service proxies blob uploads and downloads`() =
        kotlinx.coroutines.test.runTest {
            val cid = Cid.require("bafkreihdwdcefgh4dqkjv67uzcmw7ojee6xedzdetojuzjevtenxquvyku")
            val blobRef =
                BlobRef(
                    ref = CidLink(cid),
                    mimeType = "image/jpeg",
                    size = 3L,
                )
            val blobStore =
                object : PdsBlobStore {
                    override suspend fun putBlob(request: UploadBlobRequest): Result<BlobRef> {
                        assertEquals(repo, request.repo)
                        assertEquals("image/jpeg", request.contentType)
                        assertContentEquals(byteArrayOf(1, 2, 3), request.bytes)
                        return Result.success(blobRef)
                    }

                    override suspend fun getBlob(request: GetBlobRequest): Result<BlobDownload?> {
                        assertEquals(repo, request.did)
                        assertEquals(cid, request.cid)
                        return Result.success(BlobDownload(contentType = "image/jpeg", bytes = byteArrayOf(1, 2, 3)))
                    }
                }
            val service = DefaultPdsBlobService(blobStore)

            val uploaded =
                service
                    .uploadBlob(
                        UploadBlobRequest(
                            repo = repo,
                            contentType = "image/jpeg",
                            bytes = byteArrayOf(1, 2, 3),
                        ),
                    ).getOrThrow()
            val downloaded =
                service
                    .getBlob(
                        GetBlobRequest(
                            did = repo,
                            cid = cid,
                        ),
                    ).getOrThrow()

            assertEquals(blobRef, uploaded.blob)
            assertEquals("image/jpeg", downloaded?.contentType)
            assertContentEquals(byteArrayOf(1, 2, 3), downloaded?.bytes)
        }

    @Test
    fun `default sync service exports repo bytes and reports latest commit state`() =
        kotlinx.coroutines.test.runTest {
            val repoStore = DefaultRepoEngine(InMemoryRepoBlockStore())
            val syncService = DefaultPdsSyncService(repoStore)
            val record =
                buildJsonObject {
                    put("\$type", collection.toString())
                    put("content", "hello")
                }

            val firstWrite =
                repoStore
                    .createRecord(
                        repo = repo,
                        collection = collection,
                        value = record,
                        recordKey = recordKey,
                    ).getOrThrow()
            val firstHead = requireNotNull(repoStore.loadHead(repo).getOrThrow())
            repoStore
                .putRecord(
                    recordId =
                        RepoRecordId(
                            repo = repo,
                            collection = collection,
                            recordKey = RecordKey.require("entry-2"),
                        ),
                    value =
                        buildJsonObject {
                            put("\$type", collection.toString())
                            put("content", "second")
                        },
                ).getOrThrow()

            val secondHead = requireNotNull(repoStore.loadHead(repo).getOrThrow())

            val export = syncService.getRepo(GetRepoRequest(did = repo, since = Tid.fromLong(firstHead.revision))).getOrThrow()
            val latestCommit = syncService.getLatestCommit(GetLatestCommitRequest(did = repo)).getOrThrow()
            val repoStatus = syncService.getRepoStatus(GetRepoStatusRequest(did = repo)).getOrThrow()
            val exportRepo = CarCodec.read(requireNotNull(export).bytes)

            assertEquals(DefaultPdsSyncService.CAR_CONTENT_TYPE, export.contentType)
            assertEquals(repo, exportRepo.repo)
            assertEquals(listOf(secondHead.revision), exportRepo.commits.map { it.commit.revision })
            assertTrue(exportRepo.blocks.none { block -> block.cid.toString() == firstWrite.cid })
            assertNotNull(latestCommit)
            assertEquals(Tid.fromLong(secondHead.revision), latestCommit.rev)
            assertTrue(latestCommit.rev.value > Tid.fromLong(firstHead.revision).value)
            assertNotNull(repoStatus)
            assertTrue(repoStatus.active)
            assertEquals(repo, repoStatus.did)
            assertEquals(Tid.fromLong(secondHead.revision), repoStatus.rev)
        }

    @Test
    fun `default repo service enforces swapCommit validate delete commit metadata and applyWrites`() =
        kotlinx.coroutines.test.runTest {
            val blockStore = InMemoryRepoBlockStore()
            val repoStore = DefaultRepoEngine(blockStore)
            val service =
                DefaultPdsRepoService(repoStore) { _, record, validate ->
                    if ("content" !in record && validate == true) {
                        Result.failure(IllegalArgumentException("missing content"))
                    } else {
                        Result.success(RepoValidationStatus.VALID)
                    }
                }
            val validRecord =
                buildJsonObject {
                    put("\$type", collection.toString())
                    put("content", "valid")
                }
            val invalidRecord =
                buildJsonObject {
                    put("\$type", collection.toString())
                }

            val rejectedValidation =
                service.createRecord(
                    CreateRecordRequest(repo = repo, collection = collection, record = invalidRecord, validate = true),
                )
            assertIs<IllegalArgumentException>(rejectedValidation.exceptionOrNull())

            val skippedValidation =
                service
                    .createRecord(
                        CreateRecordRequest(repo = repo, collection = collection, record = invalidRecord, validate = false),
                    ).getOrThrow()
            assertEquals(RepoValidationStatus.UNKNOWN, skippedValidation.validationStatus)
            val firstCommit = assertNotNull(skippedValidation.commit).cid.toString()

            val badSwapCreate =
                service.createRecord(
                    CreateRecordRequest(repo = repo, collection = collection, record = validRecord, swapCommit = "wrong-cid"),
                )
            assertIs<InvalidSwapException>(badSwapCreate.exceptionOrNull())

            val created =
                service
                    .createRecord(
                        CreateRecordRequest(
                            repo = repo,
                            collection = collection,
                            record = validRecord,
                            recordKey = recordKey,
                            validate = true,
                            swapCommit = firstCommit,
                        ),
                    ).getOrThrow()
            assertEquals(RepoValidationStatus.VALID, created.validationStatus)
            val secondCommit = assertNotNull(created.commit).cid.toString()

            val badSwapPut =
                service.putRecord(
                    PutRecordRequest(
                        repo = repo,
                        collection = collection,
                        recordKey = recordKey,
                        record = validRecord,
                        swapCommit = firstCommit,
                    ),
                )
            assertIs<InvalidSwapException>(badSwapPut.exceptionOrNull())

            val badSwapDelete =
                service.deleteRecordWithCommit(
                    DeleteRecordRequest(repo = repo, collection = collection, recordKey = recordKey, swapCommit = firstCommit),
                )
            assertIs<InvalidSwapException>(badSwapDelete.exceptionOrNull())

            val deleted =
                service
                    .deleteRecordWithCommit(
                        DeleteRecordRequest(repo = repo, collection = collection, recordKey = recordKey, swapCommit = secondCommit),
                    ).getOrThrow()
            val afterDeleteCommit = assertNotNull(deleted.commit).cid.toString()

            val applied =
                service
                    .applyWrites(
                        ApplyWritesRequest(
                            repo = repo,
                            writes =
                                listOf(
                                    ApplyWriteOp.Create(collection, RecordKey.require("k-1"), validRecord),
                                    ApplyWriteOp.Update(collection, RecordKey.require("k-2"), validRecord),
                                    ApplyWriteOp.Delete(collection, recordKey),
                                ),
                            validate = true,
                            swapCommit = afterDeleteCommit,
                        ),
                    ).getOrThrow()
            assertNotNull(applied.commit)
            assertEquals(3, applied.results?.size)
            assertIs<ApplyWriteResult.CreateResult>(applied.results?.get(0))
            assertIs<ApplyWriteResult.UpdateResult>(applied.results?.get(1))
            assertIs<ApplyWriteResult.DeleteResult>(applied.results?.get(2))
        }

    @Test
    fun `default sync service lists blobs and serves requested blocks`() =
        kotlinx.coroutines.test.runTest {
            val blockStore = InMemoryRepoBlockStore()
            val repoStore = DefaultRepoEngine(blockStore)
            val syncService = DefaultPdsSyncService(repoStore, blockStore)
            val blobCid = Cid.require("bafkreihdwdcefgh4dqkjv67uzcmw7ojee6xedzdetojuzjevtenxquvyku")
            val recordWithBlob =
                buildJsonObject {
                    put("\$type", collection.toString())
                    put(
                        "image",
                        buildJsonObject {
                            put("\$type", "blob")
                            put("ref", buildJsonObject { put("\$link", blobCid.toString()) })
                            put("mimeType", "image/jpeg")
                            put("size", 12)
                        },
                    )
                }
            val written = repoStore.createRecord(repo, collection, recordWithBlob, recordKey).getOrThrow()
            val blobs = syncService.listBlobs(ListBlobsRequest(did = repo)).getOrThrow()
            assertEquals(listOf(blobCid), blobs.cids)

            val blocks = syncService.getBlocks(GetBlocksRequest(did = repo, cids = listOf(Cid.require(written.cid)))).getOrThrow()
            assertNotNull(blocks)
            val archive = CarCodec.readCar(blocks.bytes)
            assertEquals(listOf(Cid.require(written.cid)), archive.blocks.map { it.cid })
        }
}
