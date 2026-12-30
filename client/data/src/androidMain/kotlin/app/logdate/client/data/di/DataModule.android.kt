package app.logdate.client.data.di

import android.content.Context
import app.logdate.client.data.account.AccountKeyUnlockCoordinator
import app.logdate.client.data.account.historyOwnerAdoptionModule
import app.logdate.client.data.audio.OfflineFirstAudioTagRepository
import app.logdate.client.data.events.OfflineFirstEventRepository
import app.logdate.client.data.journals.JournalUserDataRepository
import app.logdate.client.data.journals.NativeDraftMediaQuarantine
import app.logdate.client.data.journals.NoOpJournalDataSource
import app.logdate.client.data.journals.OfflineFirstJournalContentRepository
import app.logdate.client.data.journals.OfflineFirstJournalRepository
import app.logdate.client.data.journals.OfflineFirstJournalUserDataRepository
import app.logdate.client.data.journals.RemoteJournalDataSource
import app.logdate.client.data.location.OfflineFirstActivityHistoryRepository
import app.logdate.client.data.location.OfflineFirstLocationHistoryRepository
import app.logdate.client.data.location.RoomHistoryRecordStore
import app.logdate.client.data.maintenance.DataIntegrityService
import app.logdate.client.data.media.IndexedMediaLeftovers
import app.logdate.client.data.media.OfflineIndexedMediaRepository
import app.logdate.client.data.moments.OfflineFirstMarkedMomentRepository
import app.logdate.client.data.notes.AutomaticTranscriptionStartup
import app.logdate.client.data.notes.DatabaseNotePlaceResolver
import app.logdate.client.data.notes.NativeMediaQuarantine
import app.logdate.client.data.notes.NotePlaceResolver
import app.logdate.client.data.notes.OfflineFirstJournalNotesRepository
import app.logdate.client.data.notes.StoredMediaReferenceMigration
import app.logdate.client.data.notes.StoredMediaReferenceMigrationLauncher
import app.logdate.client.data.notes.drafts.AndroidLocalEntryDraftStore
import app.logdate.client.data.notes.drafts.EntryDraftMirror
import app.logdate.client.data.notes.drafts.LocalEntryDraftStore
import app.logdate.client.data.notes.drafts.NativeEntryDraftMediaQuarantine
import app.logdate.client.data.notes.drafts.OfflineFirstEntryDraftRepository
import app.logdate.client.data.people.AndroidDeviceContactsReader
import app.logdate.client.data.people.OfflineFirstPeopleGraphRepository
import app.logdate.client.data.people.OfflineFirstPeopleRepository
import app.logdate.client.data.places.OfflineFirstUserPlacesRepository
import app.logdate.client.data.places.RoomPlaceResolutionCacheStore
import app.logdate.client.data.postcards.OfflineFirstPostcardRepository
import app.logdate.client.data.profile.OfflineFirstProfileRepository
import app.logdate.client.data.quota.AndroidRemoteQuotaDataSource
import app.logdate.client.data.restore.AndroidMediaOwnerCensus
import app.logdate.client.data.rewind.DefaultRewindGenerationManager
import app.logdate.client.data.rewind.OfflineFirstReflectionPromptResponseRepository
import app.logdate.client.data.rewind.OfflineFirstRewindRepository
import app.logdate.client.data.search.AndroidPlatformSearchIndexManager
import app.logdate.client.data.search.AndroidPlatformSearchRepository
import app.logdate.client.data.search.DataStoreRecentSearchesRepository
import app.logdate.client.data.search.OfflineFirstSearchRepository
import app.logdate.client.data.search.OfflineFirstSearchResultDetailsRepository
import app.logdate.client.data.search.RewindLookup
import app.logdate.client.data.stickers.OfflineFirstStickerRepository
import app.logdate.client.data.streak.DefaultStreakSettingsRepository
import app.logdate.client.data.timeline.OfflineFirstActivityTimelineRepository
import app.logdate.client.data.transcription.OfflineFirstTranscriptionRepository
import app.logdate.client.data.user.LocalUserDeviceRepository
import app.logdate.client.data.user.OfflineFirstUserStateRepository
import app.logdate.client.database.dao.StickerDao
import app.logdate.client.database.databaseModule
import app.logdate.client.datastore.SessionStorage
import app.logdate.client.device.crypto.AccountKeyEnvelopeCipher
import app.logdate.client.device.di.deviceInstanceModule
import app.logdate.client.device.identity.CanonicalOwnerProvider
import app.logdate.client.di.datastoreModule
import app.logdate.client.domain.places.PlaceResolutionCacheStore
import app.logdate.client.media.MediaManager
import app.logdate.client.media.storage.AndroidCanonicalMediaStore
import app.logdate.client.media.storage.AndroidMediaCollector
import app.logdate.client.media.storage.AndroidMediaReclamationJournal
import app.logdate.client.media.storage.MediaClaimFence
import app.logdate.client.media.storage.MediaOwnerCensus
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.media.storage.MediaRescuer
import app.logdate.client.networking.AtmosphereIdentityApiClient
import app.logdate.client.networking.AtmosphereIdentityApiClientContract
import app.logdate.client.networking.BlueskyMigrationApiClient
import app.logdate.client.networking.BlueskyMigrationApiClientContract
import app.logdate.client.networking.DefaultAccountKeyEnvelopeApi
import app.logdate.client.networking.EmailVerificationApiClient
import app.logdate.client.networking.EmailVerificationApiClientContract
import app.logdate.client.networking.IdentityApiClient
import app.logdate.client.networking.IdentityApiClientContract
import app.logdate.client.networking.PasskeyApiClient
import app.logdate.client.networking.PasskeyApiClientContract
import app.logdate.client.networking.QuotaApiClient
import app.logdate.client.networking.QuotaApiClientContract
import app.logdate.client.networking.httpClient
import app.logdate.client.permissions.di.permissionsModule
import app.logdate.client.repository.audio.AudioTagRepository
import app.logdate.client.repository.events.EventRepository
import app.logdate.client.repository.journals.DraftRepository
import app.logdate.client.repository.journals.EntryDraftRecoveryRepository
import app.logdate.client.repository.journals.EntryDraftRepository
import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalMergeScope
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.journals.OpenEntryDrafts
import app.logdate.client.repository.knowledge.DeviceContactsReader
import app.logdate.client.repository.knowledge.InferredPeopleRepository
import app.logdate.client.repository.knowledge.PeopleContactsRepository
import app.logdate.client.repository.knowledge.PeopleProfileRepository
import app.logdate.client.repository.knowledge.PeopleRepository
import app.logdate.client.repository.knowledge.PersonLinkRepository
import app.logdate.client.repository.location.ActivityHistoryRepository
import app.logdate.client.repository.location.HistoryRecordStore
import app.logdate.client.repository.location.LocationHistoryRepository
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.moments.MarkedMomentRepository
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.client.repository.profile.ProfileRepository
import app.logdate.client.repository.quota.RemoteQuotaDataSource
import app.logdate.client.repository.rewind.ReflectionPromptResponseRepository
import app.logdate.client.repository.rewind.RewindGenerationManager
import app.logdate.client.repository.rewind.RewindRepository
import app.logdate.client.repository.search.RecentSearchesRepository
import app.logdate.client.repository.search.SearchRepository
import app.logdate.client.repository.search.SearchResultDetailsRepository
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.client.repository.streak.StreakSettingsRepository
import app.logdate.client.repository.timeline.ActivityTimelineRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.user.UserStateRepository
import app.logdate.client.repository.user.devices.UserDeviceRepository
import app.logdate.client.sync.conflict.SyncConflictStore
import app.logdate.client.sync.conflict.retainedMediaReferences
import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.config.configModule
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val dataModule: Module =
    module {
        includes(databaseModule)
        includes(historyOwnerAdoptionModule)
        includes(blueskySignInModule)
        includes(androidAccountModule)
        includes(deviceInstanceModule)
        includes(datastoreModule)
        includes(configModule)
        includes(permissionsModule)

        // JSON serialization
        single {
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                prettyPrint = false
                encodeDefaults = true
            }
        }

        // Journals — RemoteJournalDataSource is a vestigial pre-AT-Protocol abstraction.
        // Real journal sync runs through SyncManager and the Cloud Run sync API.
        factory<RemoteJournalDataSource> { NoOpJournalDataSource }
        single<JournalUserDataRepository> { OfflineFirstJournalUserDataRepository(get()) }
        single<DraftRepository> { createLocalDraftRepository() }
        single<JournalRepository> {
            OfflineFirstJournalRepository(
                get(),
                get(),
                get(),
                syncManagerProvider = { get() },
                syncMetadataService = get(),
                database = get(),
                mergeTransactionManager = get(),
                mergeScopeChanges =
                    combine(
                        get<app.logdate.shared.config.LogDateConfigRepository>().backendUrl,
                        get<app.logdate.client.datastore.SessionStorage>().getSessionFlow(),
                    ) { _, _ -> Unit },
                currentScope = {
                    app.logdate.client.repository.journals.JournalMergeScope(
                        get<app.logdate.client.device.identity.CanonicalOwnerProvider>().getCanonicalOwnerId(),
                        get<app.logdate.shared.config.LogDateConfigRepository>().getCurrentBackendUrl().trimEnd('/'),
                    )
                },
                recoveryReceipts =
                    app.logdate.client.data.journals.RoomArchiveRecoveryReceipts(
                        get<app.logdate.client.database.LogDateDatabase>().downloadInboxDao(),
                    ),
                mediaReclamation = get<MediaReclamationJournal>(),
            )
        }

        // Notes
        single<JournalNotesRepository> {
            OfflineFirstJournalNotesRepository(
                get(), // textNoteDao
                get(), // imageNoteDao
                get(), // voiceNoteDao
                get(), // videoNoteDao
                get(), // journalContentDao
                get(), // journalRepository
                get(), // mediaCaptionDao
                get(), // notePlaceResolver
                get(), // indexedMediaRepository
                get(), // mediaManager
                get(), // transactionManager
                syncManagerProvider = { get() },
                syncMetadataService = get(),
                transcriptionRepository = get(),
                mediaReferences = get(),
                mediaReclamation = get<AndroidMediaReclamationJournal>(),
                mediaClaimFence = get<MediaClaimFence>(),
                draftSnapshots = { get<EntryDraftRecoveryRepository>().getDraftSnapshotsForRecovery() },
                journalCoverUris = { get<app.logdate.client.database.dao.JournalDao>().getAll().map { it.coverImageUri } },
                currentRecoveryScope = {
                    app.logdate.client.repository.journals.JournalMergeScope(
                        get<app.logdate.client.device.identity.CanonicalOwnerProvider>().getCanonicalOwnerId(),
                        get<app.logdate.shared.config.LogDateConfigRepository>().getCurrentBackendUrl().trimEnd('/'),
                    )
                },
                recoveryReceipts =
                    app.logdate.client.data.journals.RoomArchiveRecoveryReceipts(
                        get<app.logdate.client.database.LogDateDatabase>().downloadInboxDao(),
                    ),
                retainedMedia = {
                    getOrNull<SyncConflictStore>()?.retainedMediaReferences().orEmpty() + get<StickerDao>().mediaReferences()
                },
                automaticTranscriptionStartup = AutomaticTranscriptionStartup.DEFERRED,
            )
        }
        single {
            StoredMediaReferenceMigration(
                imageNoteDao = get(),
                audioNoteDao = get(),
                videoNoteDao = get(),
                journalDao = get(),
                mediaReferences = get(),
                rescuer = getOrNull<MediaRescuer>() ?: MediaRescuer.None,
                transcriptions = getOrNull<TranscriptionRepository>(),
                transactions = get(),
            )
        }
        single { StoredMediaReferenceMigrationLauncher { get() } }
        single {
            NativeDraftMediaQuarantine(
                get(
                    org.koin.core.qualifier
                        .named("mainDataStore"),
                ),
                get(),
            )
        }
        single {
            NativeMediaQuarantine(get(), get(), get(), get(), get(), get()) { reference -> get<MediaManager>().exists(reference) }
        }
        single<NotePlaceResolver> { DatabaseNotePlaceResolver(get()) }
        single<JournalContentRepository> {
            OfflineFirstJournalContentRepository(
                get(),
                get(),
                get(),
                syncMetadataService = get(),
                transactionManager = get(),
                recoveryReceipts =
                    app.logdate.client.data.journals.RoomArchiveRecoveryReceipts(
                        get<app.logdate.client.database.LogDateDatabase>().downloadInboxDao(),
                    ),
            )
        }

        single { OfflineFirstEntryDraftRepository(get(), get(), get(), get<MediaReclamationJournal>()) }
        single<EntryDraftRepository> { get<OfflineFirstEntryDraftRepository>() }
        single<EntryDraftRecoveryRepository> { get<OfflineFirstEntryDraftRepository>() }
        single { OpenEntryDrafts() }
        single {
            EntryDraftMirror(
                deviceDrafts = get(),
                accountDrafts = get(),
                journals = get(),
                openDrafts = get(),
                storage = get(),
                scope = get(),
            )
        }
        single { NativeEntryDraftMediaQuarantine(get()) }
        factory<LocalEntryDraftStore> { AndroidLocalEntryDraftStore(get<Context>(), get<MediaClaimFence>()) }
        single<MediaOwnerCensus> {
            AndroidMediaOwnerCensus(
                get(),
                get(
                    org.koin.core.qualifier
                        .named("mainDataStore"),
                ),
                AndroidLocalEntryDraftStore(get<Context>(), get<MediaClaimFence>()),
            )
        }

        // Only deleted entries list their files here. Discarded drafts, replaced covers and stickers keep theirs.
        single { AndroidMediaReclamationJournal(androidContext().noBackupFilesDir) }
        factory {
            AndroidMediaCollector(
                fence = get(),
                census = get(),
                references = get(),
                journal = get(),
                tickets = get(),
                store = AndroidCanonicalMediaStore(androidContext().filesDir),
                leftovers = IndexedMediaLeftovers(get(), get(), get(), get(), get(), get()),
            )
        }

        // Rewind
        single<RewindRepository> { OfflineFirstRewindRepository(get(), mediaClaimFence = get()) }
        single<RewindGenerationManager> { DefaultRewindGenerationManager(get()) }
        single<ReflectionPromptResponseRepository> { OfflineFirstReflectionPromptResponseRepository(get()) }

        // Media
        single<IndexedMediaRepository> { OfflineIndexedMediaRepository(get(), get(), get()) }

        // Postcards and stickers
        single<PostcardRepository> { OfflineFirstPostcardRepository(get()) }
        single<StickerRepository> { OfflineFirstStickerRepository(get(), get(), get(), mediaReclamation = get(), mediaClaimFence = get()) }

        // Timeline
        single<ActivityTimelineRepository> { OfflineFirstActivityTimelineRepository() }

        // Location
        single<LocationHistoryRepository> {
            OfflineFirstLocationHistoryRepository(
                get(),
                get(),
                transactionManager = get(),
                recoveryReceipts =
                    app.logdate.client.data.journals.RoomArchiveRecoveryReceipts(
                        get<app.logdate.client.database.LogDateDatabase>().downloadInboxDao(),
                    ),
                currentRecoveryScope = {
                    JournalMergeScope(
                        get<CanonicalOwnerProvider>().getCanonicalOwnerId(),
                        get<LogDateConfigRepository>().getCurrentBackendUrl().trimEnd('/'),
                    )
                },
            )
        }
        single<HistoryRecordStore> { RoomHistoryRecordStore(get()) }
        single<ActivityHistoryRepository> { OfflineFirstActivityHistoryRepository(get()) }

        // Places
        single<UserPlacesRepository> {
            OfflineFirstUserPlacesRepository(
                get(),
                transactionManager = get(),
                recoveryReceipts =
                    app.logdate.client.data.journals.RoomArchiveRecoveryReceipts(
                        get<app.logdate.client.database.LogDateDatabase>().downloadInboxDao(),
                    ),
                currentRecoveryScope = {
                    JournalMergeScope(
                        get<CanonicalOwnerProvider>().getCanonicalOwnerId(),
                        get<LogDateConfigRepository>().getCurrentBackendUrl().trimEnd('/'),
                    )
                },
            )
        }
        single<MarkedMomentRepository> {
            OfflineFirstMarkedMomentRepository(get(), get(), get())
        }
        single<app.logdate.client.repository.moments.SyncableMarkedMomentRepository> {
            get<MarkedMomentRepository>() as app.logdate.client.repository.moments.SyncableMarkedMomentRepository
        }
        single<PlaceResolutionCacheStore> { RoomPlaceResolutionCacheStore(get()) }

        // Events
        single<EventRepository> { OfflineFirstEventRepository(get(), get(), mediaClaimFence = get()) }

        // People
        single { OfflineFirstPeopleRepository(get(), mediaClaimFence = get()) }
        single {
            OfflineFirstPeopleGraphRepository(
                personDao = get(),
                inferredPersonClusterDao = get(),
                inferredPersonEvidenceDao = get(),
                personLinkDao = get(),
                personResolutionDecisionDao = get(),
                textNoteDao = get(),
                audioNoteDao = get(),
                transcriptionDao = get(),
                eventDao = get(),
                transactions = get(),
                journalNotesRepository = get(),
                eventRepository = get(),
                featureFlags = get(),
            )
        }
        single<PeopleRepository> { get<OfflineFirstPeopleRepository>() }
        single<PeopleContactsRepository> { get<OfflineFirstPeopleRepository>() }
        single<InferredPeopleRepository> { get<OfflineFirstPeopleGraphRepository>() }
        single<PersonLinkRepository> { get<OfflineFirstPeopleGraphRepository>() }
        single<PeopleProfileRepository> { get<OfflineFirstPeopleGraphRepository>() }
        single<DeviceContactsReader> { AndroidDeviceContactsReader(androidContext()) }

        // Profile
        single<ProfileRepository> {
            OfflineFirstProfileRepository(get(), currentRecoveryScope = {
                JournalMergeScope(
                    get<CanonicalOwnerProvider>().getCanonicalOwnerId(),
                    get<LogDateConfigRepository>().getCurrentBackendUrl().trimEnd('/'),
                )
            })
        }

        // User
        // No Android code keeps a device inventory yet, so Places offers no device filter.
        single<UserDeviceRepository> { LocalUserDeviceRepository }
        single<UserStateRepository> { OfflineFirstUserStateRepository(get()) }

        // Networking
        single { AccountKeyUnlockCoordinator(DefaultAccountKeyEnvelopeApi(httpClient), AccountKeyEnvelopeCipher(get()), get(), get()) }
        single<PasskeyApiClientContract> { PasskeyApiClient(httpClient, get(), get()) }
        single<EmailVerificationApiClientContract> { EmailVerificationApiClient(httpClient, get()) }
        single<IdentityApiClientContract> { IdentityApiClient(httpClient, get(), get()) }
        single<BlueskyMigrationApiClientContract> { BlueskyMigrationApiClient(httpClient, get(), get()) }
        single<AtmosphereIdentityApiClientContract> { AtmosphereIdentityApiClient(httpClient, get(), get()) }
        single<QuotaApiClientContract> { QuotaApiClient(httpClient, get(), get()) }

        // Quota
        factory<RemoteQuotaDataSource> { AndroidRemoteQuotaDataSource(get(), get()) }

        // Transcription
        single<TranscriptionRepository> {
            OfflineFirstTranscriptionRepository(
                get(), // transcriptionDao
                get(), // voiceNoteDao
                get(), // transcriptionManager
                mediaReferences = get(),
                syncMetadataService = get(),
                transactionManager = get(),
                syncManagerProvider = { get() },
                recoveryDeletions =
                    app.logdate.client.data.transcription
                        .ScopedTranscriptRecoveryDeletions(get(), get(), get()),
            )
        }

        // Ambient sound tags
        single<AudioTagRepository> {
            OfflineFirstAudioTagRepository(
                audioTagDao = get(),
            )
        }

        // Search
        single { OfflineFirstSearchRepository(searchDao = get(), personDao = get(), featureFlags = get()) }
        single {
            AndroidPlatformSearchIndexManager(
                context = androidContext(),
                searchDao = get(),
                preferencesDataSource = get(),
                externalScope = get(),
            )
        }
        single<SearchRepository> {
            AndroidPlatformSearchRepository(
                appSearchIndexManager = get(),
                roomSearchRepository = get(),
            )
        }
        single<SearchResultDetailsRepository> {
            OfflineFirstSearchResultDetailsRepository(
                get(),
                get(),
                RewindLookup { id -> get<RewindRepository>().getRewind(id).firstOrNull() },
            )
        }
        single<RecentSearchesRepository> { DataStoreRecentSearchesRepository(get()) }

        // Streaks
        single<StreakSettingsRepository> { DefaultStreakSettingsRepository(get()) }

        // Integrity
        single { DataIntegrityService(get(), get(), get(), get(), get(), get()) }
    }
