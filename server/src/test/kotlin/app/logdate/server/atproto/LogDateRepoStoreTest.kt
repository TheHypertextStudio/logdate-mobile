package app.logdate.server.atproto

import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.database.toJavaUUID
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.logdate.InMemoryLogDateCollectionsMetadataStore
import app.logdate.server.logdate.LogDateEntry
import app.logdate.server.logdate.RepoBackedLogDateCollectionsRepository
import app.logdate.shared.model.sync.DeviceId
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.InMemoryRepoBlockStore
import studio.hypertext.atproto.repo.RepoBlockStore
import studio.hypertext.atproto.repo.RepoRecordId
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Tests for [LogDateRepoStore], validating the persistence and management of
 * LogDate records within an AT Protocol repository.
 *
 * This suite ensures that records are correctly stored, listed, and deleted,
 * and that changes made through higher-level repositories are correctly
 * reflected in the underlying repository store.
 */
@OptIn(ExperimentalUuidApi::class)
class LogDateRepoStoreTest {
    // One key store per test, shared by the identity service and the repo signer the way the
    // server shares it: commits must be signed with the key the account's DID document lists.
    private val signingKeyService = SigningKeyService(InMemorySigningKeyRepository(), "test-kek")

    @Test
    fun `repo store stays stable across instances and clears when records are deleted`() =
        runTest {
            val accountRepository = InMemoryAccountRepository()
            val identityService = identityService(accountRepository)
            val account =
                identityService.ensureIdentity(
                    accountRepository.save(
                        Account(
                            id = Uuid.random(),
                            username = "alice",
                            displayName = "Alice",
                            createdAt = Clock.System.now(),
                        ),
                    ),
                )
            val repo = AtprotoDid.require(account.did!!)
            val blockStore = InMemoryRepoBlockStore()
            val collectionsRepository =
                RepoBackedLogDateCollectionsRepository(
                    accountRepository = accountRepository,
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    blockStore = blockStore,
                    metadataStore = InMemoryLogDateCollectionsMetadataStore(),
                )
            val firstStore =
                LogDateRepoStore(
                    collectionsRepository = collectionsRepository,
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    accountRepository = accountRepository,
                    blockStore = blockStore,
                )

            val created =
                firstStore
                    .createRecord(
                        repo = repo,
                        collection = LogDateRepoStore.contentCollection,
                        recordKey = RecordKey.require("entry-1"),
                        value =
                            buildJsonObject {
                                put("\$type", LogDateRepoStore.contentCollection.toString())
                                put("id", "entry-1")
                                put("type", "TEXT")
                                put("content", "hello")
                                put("createdAt", 10L)
                                put("lastUpdated", 10L)
                                put("deviceId", "device-a")
                            },
                    ).getOrThrow()
            val firstHead = firstStore.loadHead(repo).getOrThrow()

            assertNotNull(firstHead)
            assertTrue(blockStore.listBlocks(repo).getOrThrow().isNotEmpty())

            val secondStore =
                LogDateRepoStore(
                    collectionsRepository = collectionsRepository,
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    accountRepository = accountRepository,
                    blockStore = blockStore,
                )

            val secondHead = secondStore.loadHead(repo).getOrThrow()
            val listed = secondStore.listRecords(repo, LogDateRepoStore.contentCollection).getOrThrow()

            assertEquals(firstHead, secondHead)
            assertEquals(listOf(created.uri), listed.records.map { it.uri })

            assertTrue(
                secondStore
                    .deleteRecord(
                        RepoRecordId(
                            repo = repo,
                            collection = LogDateRepoStore.contentCollection,
                            recordKey = RecordKey.require("entry-1"),
                        ),
                    ).getOrThrow(),
            )
            assertNotNull(secondStore.loadHead(repo).getOrThrow())
            assertTrue(
                secondStore
                    .listRecords(repo, LogDateRepoStore.contentCollection)
                    .getOrThrow()
                    .records
                    .isEmpty(),
            )
            assertTrue(blockStore.listBlocks(repo).getOrThrow().isNotEmpty())
            assertTrue(blockStore.listCommits(repo).getOrThrow().isNotEmpty())
        }

    @Test
    fun `repo reads reflect writes performed through the canonical collections repository`() =
        runTest {
            val accountRepository = InMemoryAccountRepository()
            val identityService = identityService(accountRepository)
            val account =
                identityService.ensureIdentity(
                    accountRepository.save(
                        Account(
                            id = Uuid.random(),
                            username = "brie",
                            displayName = "Brie",
                            createdAt = Clock.System.now(),
                        ),
                    ),
                )
            val repo = AtprotoDid.require(account.did!!)
            val blockStore: RepoBlockStore = InMemoryRepoBlockStore()
            val collectionsRepository =
                RepoBackedLogDateCollectionsRepository(
                    accountRepository = accountRepository,
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    blockStore = blockStore,
                    metadataStore = InMemoryLogDateCollectionsMetadataStore(),
                )
            val store =
                LogDateRepoStore(
                    collectionsRepository = collectionsRepository,
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    accountRepository = accountRepository,
                    blockStore = blockStore,
                )

            collectionsRepository.upsertEntry(
                userId = account.id.toJavaUUID(),
                entry =
                    LogDateEntry(
                        id = "entry-sync",
                        type = "TEXT",
                        content = "from-sync",
                        mediaUri = null,
                        durationMs = 0L,
                        createdAt = 20L,
                        lastUpdated = 20L,
                        version = 0L,
                        deviceId = DeviceId("device-sync"),
                    ),
            )

            val listedAfterUpsert = store.listRecords(repo, LogDateRepoStore.contentCollection).getOrThrow()

            assertEquals(
                listOf("entry-sync"),
                listedAfterUpsert.records.map { it.uri.recordKey.toString() },
            )
            assertNotNull(store.loadHead(repo).getOrThrow())

            collectionsRepository.deleteEntry(
                userId = account.id.toJavaUUID(),
                id = "entry-sync",
                deletedAt = 30L,
            )

            val listedAfterDelete = store.listRecords(repo, LogDateRepoStore.contentCollection).getOrThrow()

            assertTrue(listedAfterDelete.records.isEmpty())
            assertNotNull(store.loadHead(repo).getOrThrow())
        }

    @Test
    fun `import accepts public collections and rejects private logdate collections`() =
        runTest {
            val accountRepository = InMemoryAccountRepository()
            val identityService = identityService(accountRepository)
            val account =
                identityService.ensureIdentity(
                    accountRepository.save(
                        Account(
                            id = Uuid.random(),
                            username = "importer",
                            displayName = "Importer",
                            createdAt = Clock.System.now(),
                        ),
                    ),
                )
            val repo = AtprotoDid.require(account.did!!)
            val targetBlockStore = InMemoryRepoBlockStore()
            val targetStore =
                LogDateRepoStore(
                    collectionsRepository =
                        RepoBackedLogDateCollectionsRepository(
                            accountRepository = accountRepository,
                            identityService = identityService,
                            signingKeyService = signingKeyService,
                            blockStore = targetBlockStore,
                            metadataStore = InMemoryLogDateCollectionsMetadataStore(),
                        ),
                    identityService = identityService,
                    signingKeyService = signingKeyService,
                    accountRepository = accountRepository,
                    blockStore = targetBlockStore,
                )

            val signer = HostedRepoCommitSigner(accountRepository, signingKeyService)
            val publicSource = DefaultRepoEngine(InMemoryRepoBlockStore(), signer = signer)
            val publicCollection = Nsid.require("app.bsky.feed.post")
            publicSource
                .createRecord(
                    repo = repo,
                    collection = publicCollection,
                    recordKey = RecordKey.require("post-1"),
                    value =
                        buildJsonObject {
                            put("\$type", publicCollection.toString())
                            put("text", "Hello from export")
                        },
                ).getOrThrow()
            val publicHead = targetStore.import(publicSource.export(repo).getOrThrow()).getOrThrow()
            assertEquals(publicHead.commitCid, targetStore.loadHead(repo).getOrThrow()?.commitCid)

            val privateSource = DefaultRepoEngine(InMemoryRepoBlockStore(), signer = signer)
            val privateCollection = Nsid.require("studio.hypertext.logdate.content")
            privateSource
                .createRecord(
                    repo = repo,
                    collection = privateCollection,
                    recordKey = RecordKey.require("priv-1"),
                    value =
                        buildJsonObject {
                            put("\$type", privateCollection.toString())
                            put("text", "Private memory")
                        },
                ).getOrThrow()
            val rejected = targetStore.import(privateSource.export(repo).getOrThrow())
            assertTrue(rejected.isFailure)
            assertTrue(rejected.exceptionOrNull() is IllegalArgumentException)
        }

    private fun identityService(accountRepository: AccountRepository): AtprotoIdentityService =
        AtprotoIdentityService(
            accountRepository = accountRepository,
            signingKeyService = signingKeyService,
            config = AtprotoIdentityConfig(handleDomain = "logdate.app", pdsServiceEndpoint = "https://logdate.app"),
        )
}
