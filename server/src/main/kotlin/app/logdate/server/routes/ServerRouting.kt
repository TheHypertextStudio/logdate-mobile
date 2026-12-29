package app.logdate.server.routes

import app.logdate.server.ServerDescriptorConfig
import app.logdate.server.accountkeys.AccountKeyEnvelopeRepository
import app.logdate.server.atproto.AtprotoInboundMigrationService
import app.logdate.server.atproto.AtprotoMigrationStateStore
import app.logdate.server.atproto.AtprotoPdsSessionService
import app.logdate.server.atproto.AtprotoServiceAuth
import app.logdate.server.atproto.AtprotoServiceAuthVerifier
import app.logdate.server.atproto.AtprotoSessionTokenService
import app.logdate.server.atproto.BlueskyPreferencesStore
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.atproto.firehose.AtprotoFirehoseConfig
import app.logdate.server.atproto.firehose.PublicRepoAccess
import app.logdate.server.atproto.firehose.RepoEventStream
import app.logdate.server.atproto.migration.BlueskyMigrationConfig
import app.logdate.server.atproto.migration.BlueskyMigrationService
import app.logdate.server.atproto.migration.KtorBlueskySourcePdsClient
import app.logdate.server.auth.AccessTokenVerifier
import app.logdate.server.auth.AccountDeletionService
import app.logdate.server.auth.AccountIdentityRepository
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.AuthMetricsRegistry
import app.logdate.server.auth.EmailVerificationService
import app.logdate.server.auth.GoogleIdTokenVerifier
import app.logdate.server.auth.RefreshTokenRevocationRepository
import app.logdate.server.auth.SessionManager
import app.logdate.server.auth.TokenService
import app.logdate.server.auth.storageModes
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.billing.CloudBillingService
import app.logdate.server.billing.StripeWebhookHandler
import app.logdate.server.billing.cloudBillingRoutes
import app.logdate.server.billing.stripeWebhookRoutes
import app.logdate.server.bluesky.BlueskyAccountContinuationService
import app.logdate.server.bluesky.BlueskyIdentityResolver
import app.logdate.server.bluesky.BlueskyOAuthRuntime
import app.logdate.server.bluesky.BlueskyPasskeyAccountService
import app.logdate.server.bluesky.JndiBlueskyTxtLookup
import app.logdate.server.bluesky.connection.AtprotoConnectionService
import app.logdate.server.bluesky.connection.AtprotoReconnectService
import app.logdate.server.database.AtprotoAppPasswordStore
import app.logdate.server.devices.AccountDeviceRepository
import app.logdate.server.devices.DeviceLinkService
import app.logdate.server.enrollment.DeviceEnrollmentRepository
import app.logdate.server.entitlements.EntitlementEnforcer
import app.logdate.server.entitlements.EntitlementService
import app.logdate.server.entitlements.PlanCatalogService
import app.logdate.server.entitlements.UsageCalculator
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.HostedPlcOperationRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.adoption.IdentityAdoptionRuntime
import app.logdate.server.logdate.CompositeLogDateMediaBlobRepository
import app.logdate.server.logdate.LegacyObjectUploads
import app.logdate.server.logdate.LogDateBackupRepository
import app.logdate.server.logdate.LogDateBlobStorage
import app.logdate.server.logdate.LogDateCollectionsRepository
import app.logdate.server.logdate.LogDateMomentsRepository
import app.logdate.server.logdate.ResourceRouteRepository
import app.logdate.server.logdate.SpaceObjectUploads
import app.logdate.server.migration.LegacyMediaCopier
import app.logdate.server.migration.SpaceMigrationHolds
import app.logdate.server.migration.SpaceMigrationService
import app.logdate.server.oauth.ExternalContentQuota
import app.logdate.server.oauth.OAuthAccessTokenService
import app.logdate.server.oauth.OAuthAuthorizationService
import app.logdate.server.oauth.OAuthConfig
import app.logdate.server.oauth.OAuthDpopVerifier
import app.logdate.server.oauth.OAuthKeyService
import app.logdate.server.oauth.OAuthNonceService
import app.logdate.server.oauth.OAuthPasskeySignInService
import app.logdate.server.passkeys.PasskeyRepository
import app.logdate.server.passkeys.RestoreCredentialService
import app.logdate.server.passkeys.WebAuthnConfig
import app.logdate.server.passkeys.WebAuthnPasskeyService
import app.logdate.server.passkeys.WebAuthnPasskeyStepUp
import app.logdate.server.ratelimit.SlidingWindowRateLimiter
import app.logdate.server.routes.sync.EmptyPullThrottle
import app.logdate.server.routes.sync.locationHistoryRoutes
import app.logdate.server.routes.sync.spaceMigrationRoutes
import app.logdate.server.space.SpaceStore
import app.logdate.server.sync.LocationHistoryRepository
import app.logdate.server.sync.SyncMetricsRegistry
import app.logdate.server.transcription.cloudTranscriptionSessionProviderFromEnvironment
import app.logdate.server.transfer.TransferSlots
import io.ktor.client.HttpClient
import io.ktor.server.application.Application
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import org.koin.ktor.ext.getKoin
import org.koin.ktor.ext.inject
import studio.hypertext.atproto.oauth.client.JvmOAuthHttp
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.PdsDiscoveryService
import studio.hypertext.atproto.pds.PdsRepoService
import studio.hypertext.atproto.pds.PdsSessionService
import studio.hypertext.atproto.pds.PdsSyncService
import studio.hypertext.atproto.pds.SessionResponse
import studio.hypertext.atproto.plc.KtorPlcDirectoryClient
import studio.hypertext.atproto.repo.RepoBlockStore

// The composition root: each function resolves what its routes need from Koin and hands it over
// as explicit parameters, so the route files themselves stay container-free and testable with
// in-memory implementations.

/** AT Protocol surface: identity, app links, OAuth, and XRPC. */
internal fun Application.atprotoRoutes(appPasswords: AtprotoAppPasswordStore? = null) {
    val accountRepository by inject<AccountRepository>()
    val tokenService by inject<TokenService>()
    val atprotoIdentityService by inject<AtprotoIdentityService>()
    val assetLinksConfig by inject<AssetLinksConfig>()
    val pdsDiscoveryService by inject<PdsDiscoveryService>()
    val pdsRepoService by inject<PdsRepoService>()
    val pdsSessionService by inject<PdsSessionService>()
    val passwordLogin = appPasswordLogin(appPasswords, pdsSessionService)
    val pdsSyncService by inject<PdsSyncService>()
    val pdsBlobService by inject<PdsBlobService>()
    val atprotoSessionTokenService by inject<AtprotoSessionTokenService>()
    val signingKeyService by inject<SigningKeyService>()
    val oauthConfig by inject<OAuthConfig>()
    val oauthAccessTokenService by inject<OAuthAccessTokenService>()
    val oauthDpopVerifier by inject<OAuthDpopVerifier>()
    val oauthNonceService by inject<OAuthNonceService>()
    val publicRepos = publicReposIfEnabled()
    val oauthPasskeySignIn = oauthPasskeySignInIfEnabled()
    val serviceAuth = AtprotoServiceAuth(accountRepository, signingKeyService)
    val preferencesStore by inject<BlueskyPreferencesStore>()
    val externalContentQuota by inject<ExternalContentQuota>()
    val inboundMigration = buildInboundMigrationIfEnabled()

    routing {
        identityRoutes(atprotoIdentityService)
        assetLinksRoutes(assetLinksConfig)
        mountAtprotoOAuthRoutes(this@atprotoRoutes, oauthPasskeySignIn)
        xrpcRoutes(
            identityService = atprotoIdentityService,
            discoveryService = pdsDiscoveryService,
            accountRepository = accountRepository,
            tokenService = tokenService,
            repoService = pdsRepoService,
            sessionService = pdsSessionService,
            syncService = pdsSyncService,
            blobService = pdsBlobService,
            atprotoSessionTokenService = atprotoSessionTokenService,
            oauthAccessTokenService = oauthAccessTokenService,
            oauthDpopVerifier = oauthDpopVerifier,
            oauthNonceService = oauthNonceService,
            publicOrigin = oauthConfig.normalizedResource,
            publicRepos = publicRepos,
            serviceAuth = serviceAuth,
            serviceProxy = if (appPasswords == null) atprotoServiceProxy(serviceAuth) else null,
            preferencesStore = preferencesStore,
            appPasswordLogin = passwordLogin,
            externalContentQuota = externalContentQuota,
            inboundMigration = inboundMigration,
        )
        route("/xrpc") { mountAtprotoMigrationRoutes(this@atprotoRoutes, oauthConfig.normalizedResource) }
    }
    publicRepos?.let { firehoseRoutes(it) }
    personalSpaceRoutes()
}

private fun Route.mountAtprotoOAuthRoutes(
    app: Application,
    oauthPasskeySignIn: OAuthPasskeySignInService?,
) {
    val oauthConfig by app.inject<OAuthConfig>()
    val oauthKeyService by app.inject<OAuthKeyService>()
    val pdsDiscoveryService by app.inject<PdsDiscoveryService>()
    val oauthAuthorizationService by app.inject<OAuthAuthorizationService>()
    val accountRepository by app.inject<AccountRepository>()
    val tokenService by app.inject<TokenService>()
    val atprotoIdentityService by app.inject<AtprotoIdentityService>()
    oauthRoutes(
        config = oauthConfig,
        keyService = oauthKeyService,
        discoveryService = pdsDiscoveryService,
        authorizationService = oauthAuthorizationService,
        accountRepository = accountRepository,
        tokenService = tokenService,
        identityService = atprotoIdentityService,
        passkeySignIn = oauthPasskeySignIn,
    )
}

private fun Route.mountAtprotoMigrationRoutes(
    app: Application,
    publicOrigin: String,
) {
    val accountRepository by app.inject<AccountRepository>()
    val tokenService by app.inject<TokenService>()
    val atprotoIdentityService by app.inject<AtprotoIdentityService>()
    val pdsBlobService by app.inject<PdsBlobService>()
    val atprotoSessionTokenService by app.inject<AtprotoSessionTokenService>()
    val signingKeyService by app.inject<SigningKeyService>()
    val oauthAccessTokenService by app.inject<OAuthAccessTokenService>()
    val oauthDpopVerifier by app.inject<OAuthDpopVerifier>()
    val oauthNonceService by app.inject<OAuthNonceService>()
    val blockStore by app.inject<RepoBlockStore>()
    val hostedPlcOperations by app.inject<HostedPlcOperationRepository>()
    val migrationStateStore by app.inject<AtprotoMigrationStateStore>()
    val webAuthnService by app.inject<WebAuthnPasskeyService>()
    xrpcMigrationRoutes(
        identityService = atprotoIdentityService,
        accountRepository = accountRepository,
        tokenService = tokenService,
        atprotoSessionTokenService = atprotoSessionTokenService,
        oauthAccessTokenService = oauthAccessTokenService,
        oauthDpopVerifier = oauthDpopVerifier,
        oauthNonceService = oauthNonceService,
        publicOrigin = publicOrigin,
        repoImportService = RepoImportService(blockStore, accountRepository, signingKeyService),
        blobService = pdsBlobService,
        signingKeyService = signingKeyService,
        hostedPlcOperationRepository = hostedPlcOperations,
        migrationStateStore = migrationStateStore,
        passkeyStepUp = WebAuthnPasskeyStepUp(webAuthnService),
    )
}

/** Signs in with an app password when the server keeps app passwords and hosts its own sessions. */
private fun appPasswordLogin(
    appPasswords: AtprotoAppPasswordStore?,
    sessionService: PdsSessionService,
): (suspend (String, String) -> SessionResponse?)? {
    val store = appPasswords ?: return null
    val service = sessionService as? AtprotoPdsSessionService ?: return null
    return { identifier, password -> service.loginWithAppPassword(identifier, password, store) }
}

/**
 * Built eagerly so a misconfigured issuer stops the server at startup instead of serving a page
 * whose passkey button can never work.
 */
private fun Application.oauthPasskeySignInIfEnabled(): OAuthPasskeySignInService? {
    val oauthConfig by inject<OAuthConfig>()
    val oauthAuthorizationService by inject<OAuthAuthorizationService>()
    val webAuthnService by inject<WebAuthnPasskeyService>()
    val accountRepository by inject<AccountRepository>()
    val atprotoIdentityService by inject<AtprotoIdentityService>()
    return oauthConfig.takeIf(OAuthConfig::passkeySignInEnabled)?.let { config ->
        OAuthPasskeySignInService(
            config = config,
            authorizationService = oauthAuthorizationService,
            webAuthnService = webAuthnService,
            accountRepository = accountRepository,
            identityService = atprotoIdentityService,
        )
    }
}

/** What strangers may read, or `null` while the repository event stream is turned off. */
private fun Application.publicReposIfEnabled(): PublicRepoAccess? {
    val firehoseConfig by inject<AtprotoFirehoseConfig>()
    return if (firehoseConfig.enabled) inject<PublicRepoAccess>().value else null
}

/** `com.atproto.sync.subscribeRepos` and `listRepos`, served only while the event stream is turned on. */
private fun Application.firehoseRoutes(publicRepos: PublicRepoAccess) {
    val stream by inject<RepoEventStream>()
    installRepoEventStream(stream, publicRepos)
}

/** `app.logdate.space.*` XRPC for the owner's own LogDate devices and linked watches, answering 501 until the server flag is on. */
private fun Application.personalSpaceRoutes() {
    val accountRepository by inject<AccountRepository>()
    val accessTokenVerifier by inject<AccessTokenVerifier>()
    val atprotoIdentityService by inject<AtprotoIdentityService>()
    val descriptorConfig by inject<ServerDescriptorConfig>()
    val spaceStore by inject<SpaceStore>()
    val blobStorage by inject<LogDateBlobStorage>()
    val entitlementEnforcer by inject<EntitlementEnforcer>()
    val transfers by inject<TransferSlots>()
    val migrationHolds by inject<SpaceMigrationHolds>()
    val spaceUploads by inject<SpaceObjectUploads>()

    routing {
        spaceXrpcRoutes(
            enabled = descriptorConfig.personalSpaceEnabled,
            store = spaceStore,
            blobStorage = blobStorage,
            auth = LogDateAccountAuth(accessTokenVerifier, accountRepository, atprotoIdentityService),
            entitlementEnforcer = entitlementEnforcer,
            transfers = transfers,
            migrationHolds = migrationHolds,
            objectUploads = spaceUploads,
        )
        comAtprotoSpaceRoutes(
            enabled = descriptorConfig.personalSpaceEnabled,
            store = spaceStore,
            blobStorage = blobStorage,
            auth = LogDateAccountAuth(accessTokenVerifier, accountRepository, atprotoIdentityService),
            oauth =
                ComAtprotoSpaceOAuth(
                    accountRepository,
                    atprotoIdentityService,
                    getKoin().get(),
                    getKoin().get(),
                    getKoin().get(),
                    getKoin().get<OAuthConfig>().normalizedResource,
                ),
            entitlementEnforcer = entitlementEnforcer,
            transfers = transfers,
            migrationHolds = migrationHolds,
            objectUploads = spaceUploads,
        )
    }
}

/** `/api/v1` account surface: server info, plans, auth, and identity management. */
internal fun Application.accountApiRoutes() {
    blueskyAccountApiRoutes()
    identityAdoptionApiRoutes()
    val accountRepository by inject<AccountRepository>()
    val accountIdentityRepository by inject<AccountIdentityRepository>()
    val sessionManager by inject<SessionManager>()
    val webAuthnService by inject<WebAuthnPasskeyService>()
    val restoreCredentialService by inject<RestoreCredentialService>()
    val atprotoIdentityService by inject<AtprotoIdentityService>()
    val tokenService by inject<TokenService>()
    val refreshTokenRevocationRepository by inject<RefreshTokenRevocationRepository>()
    val googleIdTokenVerifier by inject<GoogleIdTokenVerifier>()
    val authMetrics by inject<AuthMetricsRegistry>()
    val accountDeletionService by inject<AccountDeletionService>()
    val entitlementService by inject<EntitlementService>()
    val emailVerificationService by inject<EmailVerificationService>()
    val accountDevices by inject<AccountDeviceRepository>()
    val accountKeyEnvelopes by inject<AccountKeyEnvelopeRepository>()
    val passkeys by inject<PasskeyRepository>()
    val descriptorConfig by inject<ServerDescriptorConfig>()
    val deviceLinkService by inject<DeviceLinkService>()
    val oauthGrantRevoker by inject<OAuthAuthorizationService>()
    val accessTokenVerifier by inject<AccessTokenVerifier>()

    routing {
        route("/api/v1") {
            serverInfoRoutes(serverDescriptor())
            deviceEnrollmentRoutes(tokenService, getKoin().get(), accountRepository)
            deviceRoutes(deviceLinkService, accessTokenVerifier)
            accountDeviceRoutes(tokenService, accountDevices)
            accountKeyEnvelopeRoutes(tokenService, passkeys, accountKeyEnvelopes, descriptorConfig.encryptedAccountKeysEnabled)
            planRoutes(getKoin().get())
            cloudBillingRoutes(tokenService, getKoin().getOrNull<CloudBillingService>())
            stripeWebhookRoutes(getKoin().getOrNull<StripeWebhookHandler>())
            authV1Routes(
                accountRepository = accountRepository,
                identityRepository = accountIdentityRepository,
                sessionManager = sessionManager,
                webAuthnService = webAuthnService,
                restoreCredentialService = restoreCredentialService,
                atprotoIdentityService = atprotoIdentityService,
                tokenService = tokenService,
                refreshTokenRevocationRepository = refreshTokenRevocationRepository,
                googleIdTokenVerifier = googleIdTokenVerifier,
                metrics = authMetrics,
                accountDeletionService = accountDeletionService,
                entitlementService = entitlementService,
                emailVerificationService = emailVerificationService,
                deviceLinkService = deviceLinkService,
                accessTokenVerifier = accessTokenVerifier,
                oauthGrantRevoker = oauthGrantRevoker,
                newAccountStorageMode = descriptorConfig.newAccountStorageMode,
                credentialMutationLock = getKoin().get(),
                securityEventRepository = getKoin().get(),
                betaAccessService = getKoin().getOrNull<AccountBetaAccessService>(),
            )
        }
    }
    identityApiRegistration()
    securityEventsApiRegistration()
}

private fun Application.securityEventsApiRegistration() {
    val securityEventService by inject<app.logdate.server.auth.SecurityEventService>()
    routing {
        securityEventRoutes(securityEventService)
    }
}

/** `/api/v1` identity surface: handle, recovery key, and server signing key changes. */
private fun Application.identityApiRegistration() {
    val accountRepository by inject<AccountRepository>()
    val tokenService by inject<TokenService>()
    val atprotoIdentityService by inject<AtprotoIdentityService>()
    val signingKeyService by inject<SigningKeyService>()
    val webAuthnService by inject<WebAuthnPasskeyService>()
    val oauthAuthorizationService by inject<OAuthAuthorizationService>()
    val betaAccess = getKoin().getOrNull<AccountBetaAccessService>()
    val blueskyMigration = buildBlueskyMigrationIfEnabled()

    routing {
        route("/api/v1") {
            identityApiRoutes(
                accountRepository = accountRepository,
                tokenService = tokenService,
                atprotoIdentityService = atprotoIdentityService,
                signingKeyService = signingKeyService,
                passkeyStepUp = WebAuthnPasskeyStepUp(webAuthnService),
                oauthAuthorizationService = oauthAuthorizationService,
            )
            blueskyMigrationRoutes(
                accounts = accountRepository,
                tokens = tokenService,
                migrationService = blueskyMigration,
                betaAccess = betaAccess,
            )
        }
    }
}

private fun Application.buildInboundMigrationIfEnabled(): AtprotoInboundMigrationService? {
    val config = getKoin().getOrNull<BlueskyMigrationConfig>() ?: return null
    if (!config.enabled) return null
    val httpClient = if (config.allowLoopbackSourcePds) getKoin().get<HttpClient>() else JvmOAuthHttp.publicInternetClient()
    return AtprotoInboundMigrationService(
        enabled = true,
        serviceAuthVerifier = AtprotoServiceAuthVerifier(BlueskyIdentityResolver(httpClient, JndiBlueskyTxtLookup())),
        accountRepository = getKoin().get(),
        identityService = getKoin().get(),
        signingKeyService = getKoin().get(),
        migrationStateStore = getKoin().get(),
        sessionTokenService = getKoin().get(),
        newAccountStorageMode = getKoin().get<ServerDescriptorConfig>().newAccountStorageMode,
    )
}

private fun Application.buildBlueskyMigrationIfEnabled(): BlueskyMigrationService? {
    val config = getKoin().getOrNull<BlueskyMigrationConfig>() ?: return null
    if (!config.enabled) return null
    val accountRepository = getKoin().get<AccountRepository>()
    val signingKeyService = getKoin().get<SigningKeyService>()
    val identityConfig = getKoin().get<AtprotoIdentityConfig>()
    val httpClient = if (config.allowLoopbackSourcePds) getKoin().get<HttpClient>() else JvmOAuthHttp.publicInternetClient()
    return BlueskyMigrationService(
        config = config,
        identityResolver = BlueskyIdentityResolver(httpClient, JndiBlueskyTxtLookup()),
        sourcePds = KtorBlueskySourcePdsClient(httpClient, allowLoopback = config.allowLoopbackSourcePds),
        accountRepository = accountRepository,
        identityService = getKoin().get(),
        signingKeyService = signingKeyService,
        migrationStateStore = getKoin().get(),
        plcDirectoryClient = KtorPlcDirectoryClient(httpClient, baseUrl = identityConfig.normalizedPlcDirectoryUrl),
        repoImportService = RepoImportService(getKoin().get<RepoBlockStore>(), accountRepository, signingKeyService),
        blobService = getKoin().get<PdsBlobService>(),
        passkeyStepUp = WebAuthnPasskeyStepUp(getKoin().get<WebAuthnPasskeyService>()),
    )
}

/** `/api/v1` content surface: sync, quota, resources, and transcription. */
internal fun Application.contentApiRoutes() {
    val accountRepository by inject<AccountRepository>()
    val tokenService by inject<TokenService>()
    val entitlementService by inject<EntitlementService>()
    val entitlementEnforcer by inject<EntitlementEnforcer>()
    val usageCalculator by inject<UsageCalculator>()
    val locationHistoryRepository by inject<LocationHistoryRepository>()
    val syncMetrics by inject<SyncMetricsRegistry>()
    val diagnosticReportAvailability by inject<app.logdate.server.diagnostics.DiagnosticReportAvailability>()
    val diagnosticReportStore by inject<app.logdate.server.diagnostics.DiagnosticReportStore>()
    val blobStorage by inject<LogDateBlobStorage>()
    val logDateCollectionsRepository by inject<LogDateCollectionsRepository>()
    val logDateMediaBlobRepository by inject<CompositeLogDateMediaBlobRepository>()
    val logDateBackupRepository by inject<LogDateBackupRepository>()
    val objectUploads by inject<LegacyObjectUploads>()
    val resourceRouteRepository by inject<ResourceRouteRepository>()
    val accessTokenVerifier by inject<AccessTokenVerifier>()
    val momentsRepository by inject<LogDateMomentsRepository>()
    val syncRateLimiter = SlidingWindowRateLimiter()
    val emptyPullThrottle = EmptyPullThrottle()
    val transfers by inject<TransferSlots>()
    val accountAccess = accountRouteAccess(accountRepository, accessTokenVerifier)

    routing {
        route("/api/v1") {
            locationHistoryRoutes(tokenService, locationHistoryRepository, accountAccess.storageModes, emptyPullThrottle)
            syncRoutes(
                tokenService = tokenService,
                mediaStorage = blobStorage,
                metrics = syncMetrics,
                collectionsRepository = logDateCollectionsRepository,
                mediaBlobRepository = logDateMediaBlobRepository,
                backupRepository = logDateBackupRepository,
                entitlementEnforcer = entitlementEnforcer,
                rateLimiter = syncRateLimiter,
                diagnosticReportService = diagnosticReportService(diagnosticReportAvailability, diagnosticReportStore),
                accessTokenVerifier = accessTokenVerifier,
                momentsRepository = momentsRepository,
                storageModes = accountAccess.storageModes,
                transfers = transfers,
                objectUploads = objectUploads,
                backupAccountAuth = accountAccess.auth,
                emptyPullThrottle = emptyPullThrottle,
            )
            quotaRoutes(
                tokenService = tokenService,
                entitlementService = entitlementService,
                usageCalculator = usageCalculator,
            )
            resourceRoutes(
                accountRepository = accountRepository,
                collectionsRepository = logDateCollectionsRepository,
                resourceRouteRepository = resourceRouteRepository,
            )
        }
    }
    transcriptionApiRoutes()
}

/** `/api/v1` transcription. */
private fun Application.transcriptionApiRoutes() {
    val tokenService by inject<TokenService>()
    val entitlementService by inject<EntitlementService>()
    val httpClient by inject<HttpClient>()

    routing {
        route("/api/v1") {
            transcriptionRoutes(
                tokenService = tokenService,
                entitlementService = entitlementService,
                sessionProvider = cloudTranscriptionSessionProviderFromEnvironment(httpClient),
            )
        }
    }
}

/** `/api/v1/space-migration`: moving existing journals into personal spaces, and switching moved ones back. */
internal fun Application.spaceMigrationApiRoutes() {
    val accountRepository by inject<AccountRepository>()
    val tokenService by inject<TokenService>()
    val syncMetrics by inject<SyncMetricsRegistry>()
    val transfers by inject<TransferSlots>()
    val descriptorConfig by inject<ServerDescriptorConfig>()
    val migrationService by inject<SpaceMigrationService>()
    val mediaCopier by inject<LegacyMediaCopier>()

    routing {
        route("/api/v1") {
            spaceMigrationRoutes(
                tokenService = tokenService,
                service = migrationService,
                copier = mediaCopier,
                accounts = accountRepository,
                transfers = transfers,
                metrics = syncMetrics,
                newMoves = { descriptorConfig.movesJournalsToPersonalSpaces },
            )
        }
    }
}

private fun diagnosticReportService(
    availability: app.logdate.server.diagnostics.DiagnosticReportAvailability,
    store: app.logdate.server.diagnostics.DiagnosticReportStore,
): app.logdate.server.diagnostics.DiagnosticReportService? =
    availability.keyring
        ?.takeIf { availability.enabled }
        ?.let {
            app.logdate.server.diagnostics
                .DiagnosticReportService(store, it)
        }

private fun Application.serverDescriptor() =
    inject<ServerDescriptorConfig>().value.toDescriptor(
        identityConfig = inject<AtprotoIdentityConfig>().value,
        webAuthnRpId = inject<WebAuthnConfig>().value.relyingPartyId,
        webAuthnRpName = inject<WebAuthnConfig>().value.relyingPartyName,
        diagnosticReportsEnabled = inject<app.logdate.server.diagnostics.DiagnosticReportAvailability>().value.enabled,
        blueskySignInEnabled = getKoin().getOrNull<BlueskyOAuthRuntime>() != null,
        atprotoConnectionEnabled = getKoin().getOrNull<AtprotoConnectionService>() != null,
        identityAdoptionEnabled = getKoin().getOrNull<IdentityAdoptionRuntime>() != null,
    )

internal fun Application.blueskyApiRoutes() {
    val runtime = getKoin().getOrNull<BlueskyOAuthRuntime>() ?: return
    routing {
        blueskyMetadataRoutes(runtime.client)
        blueskyCallbackRoutes(runtime.signIn, staging = runtime.stagingBrowserReturn)
    }
}

internal fun Application.blueskyAccountApiRoutes() {
    val runtime = getKoin().getOrNull<BlueskyOAuthRuntime>() ?: return
    check(getKoin().get<ServerDescriptorConfig>().personalSpaceEnabled) { "Bluesky sign-in requires personal-space storage" }
    val continuations = getKoin().get<BlueskyAccountContinuationService>()
    val confirmations = getKoin().get<BlueskyPasskeyAccountService>()
    val accounts = getKoin().get<AccountRepository>()
    val identities = getKoin().get<AccountIdentityRepository>()
    val passkeys = getKoin().get<WebAuthnPasskeyService>()
    val hostedIdentities = getKoin().get<AtprotoIdentityService>()
    val tokens = getKoin().get<TokenService>()
    routing {
        route("/api/v1") {
            blueskyAccountRoutes(continuations, confirmations, runtime.signIn) { account ->
                issueAuthResponse(account, accounts, identities, passkeys, hostedIdentities, tokens, passkeyConfirmed = true)
            }
            getKoin().getOrNull<AtprotoConnectionService>()?.let { connection ->
                atprotoConnectionRoutes(
                    accounts = accounts,
                    tokens = tokens,
                    service = connection,
                    metrics = getKoin().get<AuthMetricsRegistry>(),
                    reconnect = getKoin().get<AtprotoReconnectService>(),
                    betaAccess = getKoin().getOrNull<AccountBetaAccessService>(),
                    externalPdsEnabled = runtime.externalPdsEnabled,
                )
            }
        }
    }
}
