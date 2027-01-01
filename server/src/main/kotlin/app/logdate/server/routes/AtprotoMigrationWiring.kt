package app.logdate.server.routes

import app.logdate.server.ServerDescriptorConfig
import app.logdate.server.atproto.AtprotoInboundMigrationService
import app.logdate.server.atproto.AtprotoMigrationStateStore
import app.logdate.server.atproto.AtprotoServiceAuthVerifier
import app.logdate.server.atproto.AtprotoSessionTokenService
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.atproto.migration.BlueskyMigrationConfig
import app.logdate.server.atproto.migration.BlueskyMigrationService
import app.logdate.server.atproto.migration.KtorBlueskySourcePdsClient
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.TokenService
import app.logdate.server.bluesky.BlueskyIdentityResolver
import app.logdate.server.bluesky.JndiBlueskyTxtLookup
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.HostedPlcOperationRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.oauth.OAuthAccessTokenService
import app.logdate.server.oauth.OAuthAuthorizationService
import app.logdate.server.oauth.OAuthConfig
import app.logdate.server.oauth.OAuthDpopVerifier
import app.logdate.server.oauth.OAuthKeyService
import app.logdate.server.oauth.OAuthNonceService
import app.logdate.server.oauth.OAuthPasskeySignInService
import app.logdate.server.passkeys.WebAuthnPasskeyService
import app.logdate.server.passkeys.WebAuthnPasskeyStepUp
import io.ktor.client.HttpClient
import io.ktor.server.application.Application
import io.ktor.server.routing.Route
import org.koin.ktor.ext.getKoin
import org.koin.ktor.ext.inject
import studio.hypertext.atproto.oauth.client.JvmOAuthHttp
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.PdsDiscoveryService
import studio.hypertext.atproto.plc.KtorPlcDirectoryClient
import studio.hypertext.atproto.repo.RepoBlockStore

internal fun Route.mountAtprotoOAuthRoutes(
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

internal fun Route.mountAtprotoMigrationRoutes(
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

/**
 * Built eagerly so a misconfigured issuer stops the server at startup instead of serving a page
 * whose passkey button can never work.
 */
internal fun Application.oauthPasskeySignInIfEnabled(): OAuthPasskeySignInService? {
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

internal fun Application.buildInboundMigrationIfEnabled(): AtprotoInboundMigrationService? {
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

internal fun Application.buildBlueskyMigrationIfEnabled(): BlueskyMigrationService? {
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
