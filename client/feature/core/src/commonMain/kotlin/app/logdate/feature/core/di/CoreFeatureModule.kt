package app.logdate.feature.core.di

import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.device.crypto.IdentityKeyManager
import app.logdate.client.device.crypto.KeyBackupPreference
import app.logdate.client.domain.account.EmailVerificationAvailability
import app.logdate.client.domain.account.EnqueueAllLocalDataUseCase
import app.logdate.client.domain.account.GetCurrentEntitlementUseCase
import app.logdate.client.domain.account.VerifyEmailUseCase
import app.logdate.client.domain.assistants.DeviceAssistantAccessStore
import app.logdate.client.domain.di.accountModule
import app.logdate.client.domain.di.domainModule
import app.logdate.client.domain.identity.ObserveUserIdentityUseCase
import app.logdate.client.domain.journals.GetCurrentUserJournalsUseCase
import app.logdate.client.domain.quota.ObserveCloudQuotaUseCase
import app.logdate.client.domain.storage.DeleteStoredItemsUseCase
import app.logdate.client.domain.storage.ObserveStoredItemsUseCase
import app.logdate.client.domain.storage.StoredKind
import app.logdate.client.location.di.locationSettingsModule
import app.logdate.client.permissions.PasskeyManager
import app.logdate.client.repository.account.AtmosphereIdentityRepository
import app.logdate.client.repository.account.AtmospherePasskeyConfirmer
import app.logdate.client.repository.account.BlueskyMigrationAvailability
import app.logdate.client.repository.account.BlueskyMigrationRepository
import app.logdate.client.repository.account.PasskeyAccountRepository
import app.logdate.client.repository.account.PasskeyConfirmations
import app.logdate.client.sync.diagnostics.DiagnosticReportingController
import app.logdate.client.sync.peer.removal.WatchRemovalAccess
import app.logdate.feature.core.AppViewModel
import app.logdate.feature.core.account.CloudAccountOnboardingViewModel
import app.logdate.feature.core.assistants.AndroidAssistantsViewModel
import app.logdate.feature.core.export.UserDataExportViewModel
import app.logdate.feature.core.feedback.FeedbackViewModel
import app.logdate.feature.core.main.HomeViewModel
import app.logdate.feature.core.people.ui.PeopleDirectoryViewModel
import app.logdate.feature.core.people.ui.PeopleInboxViewModel
import app.logdate.feature.core.people.ui.PeopleSettingsViewModel
import app.logdate.feature.core.people.ui.PersonDetailViewModel
import app.logdate.feature.core.profile.ui.ProfileViewModel
import app.logdate.feature.core.restore.UserDataRestoreViewModel
import app.logdate.feature.core.settings.account.AccountViewModel
import app.logdate.feature.core.settings.account.ConnectedServer
import app.logdate.feature.core.settings.account.DefaultConnectedServer
import app.logdate.feature.core.settings.account.atmosphere.AtmosphereIdentityViewModel
import app.logdate.feature.core.settings.account.atmosphere.loadAtmosphereEntrySummary
import app.logdate.feature.core.settings.account.delete.DeleteAccountViewModel
import app.logdate.feature.core.settings.account.hosting.HostingViewModel
import app.logdate.feature.core.settings.account.migration.BlueskyMigrationViewModel
import app.logdate.feature.core.settings.account.move.DefaultServerMover
import app.logdate.feature.core.settings.account.move.LocalDataSurvey
import app.logdate.feature.core.settings.account.move.MoveServerViewModel
import app.logdate.feature.core.settings.account.move.ServerMove
import app.logdate.feature.core.settings.account.move.ServerMoveStore
import app.logdate.feature.core.settings.account.plan.CloudPlanViewModel
import app.logdate.feature.core.settings.account.plan.cleanup.StorageCleanupViewModel
import app.logdate.feature.core.settings.account.recovery.AutomaticAccountRecovery
import app.logdate.feature.core.settings.account.recovery.IdentityAccountRecovery
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyController
import app.logdate.feature.core.settings.account.recovery.RecoveryPhraseViewModel
import app.logdate.feature.core.settings.account.recovery.accountRecoveryOffered
import app.logdate.feature.core.settings.account.recovery.passkeysSupported
import app.logdate.feature.core.settings.account.signin.SignInMethodsViewModel
import app.logdate.feature.core.settings.account.watchAtSignOut
import app.logdate.feature.core.settings.ui.AdvancedSettingsViewModel
import app.logdate.feature.core.settings.ui.AutomaticDiagnosticReportingViewModel
import app.logdate.feature.core.settings.ui.DangerZoneSettingsViewModel
import app.logdate.feature.core.settings.ui.DataSettingsViewModel
import app.logdate.feature.core.settings.ui.DayBoundarySettingsViewModel
import app.logdate.feature.core.settings.ui.DeviceEraser
import app.logdate.feature.core.settings.ui.FeatureSwitches
import app.logdate.feature.core.settings.ui.KeyBackupChoiceViewModel
import app.logdate.feature.core.settings.ui.LibrarySettingsViewModel
import app.logdate.feature.core.settings.ui.LocalDiagnosticsViewModel
import app.logdate.feature.core.settings.ui.LocationSettingsViewModel
import app.logdate.feature.core.settings.ui.MemoriesSettingsViewModel
import app.logdate.feature.core.settings.ui.PlacesBetaSettingsViewModel
import app.logdate.feature.core.settings.ui.PrivacySettingsViewModel
import app.logdate.feature.core.settings.ui.RecoveryPhraseEntryViewModel
import app.logdate.feature.core.settings.ui.ServerConfigurationCoordinator
import app.logdate.feature.core.settings.ui.SettingsOverviewViewModel
import app.logdate.feature.core.settings.ui.StreakSettingsViewModel
import app.logdate.feature.core.settings.ui.TimelineSettingsViewModel
import app.logdate.feature.core.settings.ui.VoiceNotesSettingsViewModel
import app.logdate.feature.core.streak.CampfireViewModel
import app.logdate.feature.core.sync.StorageRefusal
import app.logdate.feature.core.sync.SyncPresentationViewModel
import app.logdate.shared.config.LogDateConfigRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Feature module exposing core app screens and functionality.
 */
val coreFeatureModule: Module =
    module {
        includes(corePlatformModule)
        includes(domainModule)
        includes(accountModule)
        includes(devicesModule)
        includes(locationSettingsModule)
        includes(labsSettingsModule)

        factory { ServerConfigurationCoordinator(get(), get(), get()) }
        factory<ConnectedServer> { DefaultConnectedServer(get(), get(), get()) }
        single {
            AutomaticAccountRecovery(
                recovery =
                    IdentityAccountRecovery(
                        identity = get(),
                        isOffered =
                            accountRecoveryOffered(
                                featureFlags = get(),
                                connectedServer = get(),
                                passkeysSupported = passkeysSupported(get()),
                            ),
                    ),
                loadPhrase = { get<IdentityKeyManager>().getStoredRecoveryPhrase()?.words },
                signedInAccount = get<app.logdate.client.datastore.SessionStorage>().getSessionFlow().map { it?.accountId },
                passkeyConfirmations = get<PasskeyConfirmations>().latest,
                scope = get(),
            )
        }
        viewModel {
            AppViewModel(
                userStateRepository = get(),
                biometricGatekeeper = get(),
                networkMonitor = get(),
                sessionStorage = get(),
                tryRestoreSignInUseCase = get(),
                onCloudRestoreSignIn = { getOrNull<CloudRestoreAction>()?.invoke() },
            )
        }
        viewModel {
            AccountViewModel(
                accountRepository = get(),
                userIdentity = get<ObserveUserIdentityUseCase>()(),
                connectedServer = get(),
                hasRecoveryPhrase = { get<IdentityKeyManager>().hasIdentityKey() },
                isEmailVerificationAvailable = { get<EmailVerificationAvailability>().isAvailable() },
                verifyEmail = { get<VerifyEmailUseCase>()() },
                accountRecovery = get<AutomaticAccountRecovery>().state,
                linkedWatch = { watchAtSignOut(getOrNull<WatchRemovalAccess>()?.unsentOnLinkedWatches().orEmpty()) },
                identityCustodyFactory = { scope ->
                    IdentityCustodyController(
                        identity = get(),
                        connectedServer = get(),
                        loadRecoveryPhrase = { get<IdentityKeyManager>().getStoredRecoveryPhrase()?.words },
                        scope = scope,
                        featureEnabled = get<FeatureFlagStore>().observe(FeatureFlag.IDENTITY_RECOVERY_KEY),
                    )
                },
                atmosphereAvailability = { getOrNull<AtmosphereIdentityRepository>()?.let { loadAtmosphereEntrySummary(it) } },
            )
        }
        viewModel {
            AtmosphereIdentityViewModel(
                repository = get<AtmosphereIdentityRepository>(),
                passkeyConfirmer = get<AtmospherePasskeyConfirmer>(),
            )
        }
        viewModel { BlueskyMigrationViewModel(repository = get()) }
        viewModel {
            RecoveryPhraseViewModel(
                gatekeeper = get(),
                loadPhrase = { get<IdentityKeyManager>().getStoredRecoveryPhrase()?.words },
                recovery = get(),
                identityCustodyFactory = { scope ->
                    IdentityCustodyController(
                        identity = get(),
                        connectedServer = get(),
                        loadRecoveryPhrase = { get<IdentityKeyManager>().getStoredRecoveryPhrase()?.words },
                        scope = scope,
                        featureEnabled = get<FeatureFlagStore>().observe(FeatureFlag.IDENTITY_RECOVERY_KEY),
                    )
                },
            )
        }
        viewModel { CloudPlanViewModel(billing = get(), storageUse = get<ObserveCloudQuotaUseCase>()()) }
        viewModel { (kind: StoredKind) ->
            StorageCleanupViewModel(
                kind = kind,
                observeItems = get<ObserveStoredItemsUseCase>()::invoke,
                deleteItems = get<DeleteStoredItemsUseCase>()::invoke,
            )
        }
        viewModel {
            HostingViewModel(
                connectedServer = get(),
                canMoveAccount = { get<PasskeyManager>().getCapabilities().isSupported },
                canMoveAtmosphereAccount = {
                    val repo = getOrNull<BlueskyMigrationRepository>() ?: return@HostingViewModel false
                    repo.checkAvailability().getOrNull() is BlueskyMigrationAvailability.Available
                },
            )
        }
        factory { ServerMoveStore(get()) }
        factory { LocalDataSurvey(get(), get()) }
        factory<ServerMove> {
            DefaultServerMover(
                configRepository = get(),
                scopedAccounts = get(),
                vault = get(),
                sessionStorage = get(),
                accountRepository = get(),
                syncManager = get(),
                mediaSyncRefStore = get(),
                enqueueAllLocalData = { get<EnqueueAllLocalDataUseCase>()() },
                localDataSurvey = { get<LocalDataSurvey>()() },
                moveStore = get(),
            )
        }
        viewModel {
            MoveServerViewModel(
                move = get(),
                checkServer = { address -> get<ServerConfigurationCoordinator>().check(address) },
                currentAccount = { get<PasskeyAccountRepository>().currentAccount.value },
            )
        }
        viewModel {
            DeleteAccountViewModel(
                accountRepository = get(),
                connectedServer = get(),
                eraseThisDevice = { get<DeviceEraser>().eraseEverything() },
            )
        }
        viewModel { SettingsOverviewViewModel(get(), get(), get()) }
        viewModel { LibrarySettingsViewModel(get()) }
        viewModel {
            val androidAssistants =
                if (getOrNull<Boolean>(named("supportsAndroidAssistants")) == true) {
                    val enabled = get<FeatureFlagStore>().observe(FeatureFlag.APP_FUNCTIONS)
                    combine(enabled, get<DeviceAssistantAccessStore>().observe()) { on, access -> access.capabilities.takeIf { on } }
                } else {
                    flowOf(null)
                }
            PrivacySettingsViewModel(
                get(),
                get(),
                get(),
                supportsSystemSearchVisibilityToggle = getOrNull(named("supportsSystemSearchVisibilityToggle")) ?: false,
                androidAssistants = androidAssistants,
            )
        }
        viewModel {
            AndroidAssistantsViewModel(
                access = get<DeviceAssistantAccessStore>().observe(),
                saveAccess = get<DeviceAssistantAccessStore>()::set,
                journals = get<GetCurrentUserJournalsUseCase>()(),
            )
        }
        viewModel { LocalDiagnosticsViewModel(get(), get(), get()) }
        viewModel { FeedbackViewModel(get(), get(), get()) }
        viewModel {
            SignInMethodsViewModel(
                accountRepository = get(),
                passkeyManager = get(),
                defaultPasskeyName = { get<LogDateConfigRepository>().getCurrentServerDescriptor()?.passkey?.rpName },
            )
        }
        viewModel {
            RecoveryPhraseEntryViewModel(
                recoverIdentityUseCase = get(),
                onRecoverySuccess = { getOrNull<CloudRestoreAction>()?.invoke() },
            )
        }
        viewModel {
            DataSettingsViewModel(
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
            )
        }
        viewModel { KeyBackupChoiceViewModel(getOrNull<KeyBackupPreference>(), getOrNull<FeatureFlagStore>()) }
        viewModel { UserDataExportViewModel(get(), get()) }
        viewModel { UserDataRestoreViewModel(get(), get()) }
        viewModel { AdvancedSettingsViewModel(appUpdateController = get(), preferences = get()) }
        factory { DeviceEraser(get(), get(), get(), get(), get()) }
        viewModel { DangerZoneSettingsViewModel(get()) }
        viewModel {
            HomeViewModel(
                getStreamingTimelineUseCase = get(),
                getTimelinePageUseCase = get(),
                notesRepository = get(),
                getHomeRecommendation = get(),
                linkNoteToEvent = get(),
                getJournalMembership = get(),
                transcriptionRepository = get(),
                preferencesDataSource = get(),
                userStateRepository = get(),
            )
        }
        viewModel { (date: kotlinx.datetime.LocalDate) ->
            app.logdate.feature.core.main.TimelineDayViewModel(
                date = date,
                notesRepository = get(),
                eventRepository = get(),
                buildDay = get<app.logdate.client.domain.timeline.GetTimelineDayUseCase>(),
                getJournalMembership = get(),
                linkNoteToEvent = get(),
                transcriptionRepository = get(),
                eventsEnabled = get<app.logdate.client.datastore.LogdatePreferencesDataSource>().observeEventsEnabled(),
            )
        }
        viewModel { CloudAccountOnboardingViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        viewModel { LocationSettingsViewModel(get()) }
        viewModel { MemoriesSettingsViewModel(get(), get(), get()) }
        viewModel { VoiceNotesSettingsViewModel(get(), get(), getOrNull(), getOrNull()) }
        viewModel { StreakSettingsViewModel(get(), get(), get()) }
        viewModel { TimelineSettingsViewModel(get(), get(), get()) }
        viewModel { DayBoundarySettingsViewModel(get(), get(), get()) }
        viewModel { ProfileViewModel(get(), get(), get(), get(), get()) }
        single(createdAtStart = true) { FeatureSwitches(get()) }
        viewModel { PeopleSettingsViewModel(get(), get(), get(), get(), get()) }
        viewModel { PeopleDirectoryViewModel(get(), get()) }
        viewModel { PeopleInboxViewModel(get()) }
        viewModel { PersonDetailViewModel(get(), get(), get()) }
        viewModel {
            SyncPresentationViewModel(
                syncManager = get(),
                sessionStorage = get(),
                cloudArchiveStatusSource = getOrNull(),
                describeStorageRefusal = {
                    (get<GetCurrentEntitlementUseCase>()() as? GetCurrentEntitlementUseCase.Result.Success)
                        ?.let { StorageRefusal.of(it.entitlement) }
                },
            )
        }
        viewModel { CampfireViewModel(observeCampfire = get()) }
        viewModel { PlacesBetaSettingsViewModel(get()) }
        viewModel { AutomaticDiagnosticReportingViewModel(get<DiagnosticReportingController>()) }
    }
