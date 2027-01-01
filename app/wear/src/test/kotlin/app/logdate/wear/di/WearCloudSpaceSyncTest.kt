package app.logdate.wear.di

import android.content.Context
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.dao.sync.SpaceRecordStateDao
import app.logdate.client.datastore.KeyValueStorage
import app.logdate.client.datastore.OriginBoundSession
import app.logdate.client.datastore.SessionStorage
import app.logdate.client.datastore.UserSession
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.device.crypto.IdentityKeyManager
import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.journals.SyncableDraftRepository
import app.logdate.client.repository.journals.SyncableJournalContentRepository
import app.logdate.client.repository.journals.SyncableJournalNotesRepository
import app.logdate.client.repository.journals.SyncableJournalRepository
import app.logdate.client.repository.moments.SyncableMarkedMomentRepository
import app.logdate.client.sync.cloud.account.ServerAccountStore
import app.logdate.client.sync.cloud.account.ServerReportedAccount
import app.logdate.client.sync.conflict.ConflictResolver
import app.logdate.client.sync.di.SyncQualifiers
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.client.sync.peer.delivery.PeerDeliveryLedger
import app.logdate.client.sync.space.SpaceRoute
import app.logdate.client.sync.space.SpaceSyncDependencies
import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.model.AccountStorageMode
import app.logdate.shared.model.DeploymentKind
import app.logdate.shared.model.Journal
import app.logdate.shared.model.ServerDescriptor
import app.logdate.shared.model.ServerProtocolFeature
import app.logdate.wear.sync.v2.delivery.WatchDeliveryPeer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.koin.core.KoinApplication
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Instant

/** Regression test proving Wear's Koin graph wires SpaceKind bindings into SpaceRecordRegistry. */
class WearCloudSpaceSyncTest {
    private lateinit var graph: KoinApplication
    private lateinit var flags: FeatureFlagStore
    private lateinit var config: LogDateConfigRepository
    private lateinit var storage: KeyValueStorage

    private val stored = mutableMapOf<String, String>()
    private val origin = "https://cloud.example"

    @Before
    fun setup() {
        stored.clear()
        flags = mockk(relaxed = true)
        config = mockk(relaxed = true)
        storage = mockk(relaxed = true)
        coEvery { storage.getString(any()) } answers { stored[firstArg()] }
        coEvery { storage.putString(any(), any()) } answers { stored[firstArg()] = secondArg() }
        coEvery { storage.putStringOrThrow(any(), any()) } answers { stored[firstArg()] = secondArg() }
        coEvery { storage.remove(any()) } answers { stored.remove(firstArg()) }
        coEvery { flags.isEnabled(FeatureFlag.PERSONAL_SPACE) } returns true
        every { config.getCurrentServerDescriptor() } returns
            ServerDescriptor(
                serverOrigin = origin,
                apiBaseUrl = "$origin/api/v1",
                deploymentKind = DeploymentKind.FIRST_PARTY,
                displayName = "LogDate Cloud",
                protocolFeatures = listOf(ServerProtocolFeature.PERSONAL_SPACE_V1),
            )
        every { config.getCurrentBackendUrl() } returns "$origin/api/v1"

        val database = mockk<LogDateDatabase>(relaxed = true)
        every { database.spaceRecordStateDao() } returns mockk<SpaceRecordStateDao>(relaxed = true)
        val journalRepo = mockk<SyncableJournalRepository>(relaxed = true, moreInterfaces = arrayOf(SyncableDraftRepository::class))
        val notesRepo = mockk<SyncableJournalNotesRepository>(relaxed = true)
        val momentRepo = mockk<SyncableMarkedMomentRepository>(relaxed = true)
        val journalResolver = mockk<ConflictResolver<Journal>>(relaxed = true)
        val noteResolver = mockk<ConflictResolver<JournalNote>>(relaxed = true)
        val sessions = mockk<SessionStorage>(relaxed = true)
        every { sessions.getOriginBoundSession() } returns
            OriginBoundSession(
                session =
                    UserSession(
                        accessToken = "watch-token",
                        refreshToken = "watch-refresh",
                        accountId = "acct-1",
                    ),
                origin = origin,
            )

        graph =
            koinApplication {
                modules(
                    wearCloudSyncModule,
                    module {
                        single<Context> { mockk(relaxed = true) }
                        single<LogDateDatabase> { database }
                        single<KeyValueStorage> { storage }
                        single<SessionStorage> { sessions }
                        single<FeatureFlagStore> { flags }
                        single<LogDateConfigRepository> { config }
                        single<IdentityKeyManager> { mockk(relaxed = true) }
                        single<JournalRepository> { journalRepo }
                        single<JournalNotesRepository> { notesRepo }
                        single<SyncableMarkedMomentRepository> { momentRepo }
                        single<JournalContentRepository>(WatchCloud) { mockk<SyncableJournalContentRepository>(relaxed = true) }
                        single<ConflictResolver<Journal>>(named(SyncQualifiers.JOURNAL_CONFLICT_RESOLVER)) { journalResolver }
                        single<ConflictResolver<JournalNote>>(named(SyncQualifiers.NOTE_CONFLICT_RESOLVER)) { noteResolver }
                        single<PeerDeliveryLedger> { mockk(relaxed = true) }
                        single<WatchDeliveryPeer> { mockk(relaxed = true) }
                        single<SyncMetadataService> { mockk(relaxed = true) }
                    },
                )
            }
    }

    @After
    fun teardown() {
        graph.close()
    }

    @Test
    fun wearRegistersAllExpectedSpaceKindsAndRoutesToPersonalSpaceWhenEnabled() =
        runTest {
            val dependencies = graph.koin.get<SpaceSyncDependencies>(WatchCloud)
            val expectedTypes =
                listOf(
                    EntityType.JOURNAL,
                    EntityType.ASSOCIATION,
                    EntityType.DRAFT,
                    EntityType.MOMENT,
                    EntityType.NOTE,
                )
            expectedTypes.forEach { entityType ->
                assertNotNull(
                    dependencies.registry.forEntityType(entityType),
                    "Wear SpaceRecordRegistry must register SpaceKind for $entityType",
                )
            }

            val accounts = graph.koin.get<ServerAccountStore>()
            val now = Instant.fromEpochSeconds(1_767_000_000)
            accounts.write(
                ServerReportedAccount(
                    origin = origin,
                    accountId = "acct-1",
                    username = "watchowner",
                    displayName = "Watch Owner",
                    did = "did:plc:watchowner",
                    handle = "watch.example",
                    createdAt = now,
                    updatedAt = now,
                    storageMode = AccountStorageMode.PERSONAL_SPACE_V1,
                ),
            )

            assertEquals(SpaceRoute.Space, dependencies.gate.route())

            // Mirrors SpaceSync.activeKind(): non-null for every registered watch entity type when routing to Space.
            expectedTypes.forEach { entityType ->
                val activeKind = dependencies.registry.forEntityType(entityType)?.takeIf { dependencies.gate.route() == SpaceRoute.Space }
                assertNotNull(activeKind, "activeKind($entityType) must be non-null on Wear for PERSONAL_SPACE_V1")
            }

            coEvery { flags.isEnabled(FeatureFlag.PERSONAL_SPACE) } returns false
            assertIs<SpaceRoute.Blocked>(dependencies.gate.route())
        }
}
