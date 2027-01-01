package app.logdate.server.di

import app.logdate.server.atproto.migration.BlueskyMigrationConfig
import app.logdate.server.config.AtprotoSessionSecret
import app.logdate.server.config.AtprotoSigningKeyKek
import app.logdate.server.config.AtprotoSigningKeyKekDecryptOnly
import app.logdate.server.config.RuntimeProfile
import app.logdate.server.database.PostgreSQLOAuthReplayStore
import app.logdate.server.database.PostgreSQLOAuthRuntimeStateRepository
import app.logdate.server.database.PostgreSQLOAuthSigningKeyRepository
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.PlcIdentityService
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.oauth.ExternalContentQuota
import app.logdate.server.oauth.ExternalContentUsageStore
import app.logdate.server.oauth.InMemoryExternalContentUsageStore
import app.logdate.server.oauth.InMemoryOAuthReplayStore
import app.logdate.server.oauth.InMemoryOAuthRuntimeStateRepository
import app.logdate.server.oauth.InMemoryOAuthSigningKeyRepository
import app.logdate.server.oauth.OAuthAccessTokenService
import app.logdate.server.oauth.OAuthAuthorizationService
import app.logdate.server.oauth.OAuthClientMetadataResolver
import app.logdate.server.oauth.OAuthConfig
import app.logdate.server.oauth.OAuthDpopVerifier
import app.logdate.server.oauth.OAuthKeyRotationPolicy
import app.logdate.server.oauth.OAuthKeyService
import app.logdate.server.oauth.OAuthNonceService
import app.logdate.server.oauth.OAuthPermissionSetResolver
import app.logdate.server.oauth.OAuthReplayStore
import app.logdate.server.oauth.OAuthRuntimeStateRepository
import app.logdate.server.oauth.OAuthSigningKeyRepository
import app.logdate.server.oauth.PostgreSQLExternalContentUsageStore
import app.logdate.server.oauth.RemoteOAuthPermissionSetResolver
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.module.Module
import studio.hypertext.atproto.oauth.client.JvmOAuthHttp
import studio.hypertext.atproto.plc.KtorPlcDirectoryClient

private const val OUTBOUND_CONNECT_TIMEOUT_MILLIS = 10_000L
private const val OUTBOUND_REQUEST_TIMEOUT_MILLIS = 30_000L

/** Koin definitions for AT Protocol OAuth, external content quotas, and inbound migration config. */
internal fun Module.atprotoOAuthDefinitions(isDatabaseAvailable: Boolean) {
    atprotoIdentityCoreDefinitions()
    atprotoOAuthStoreDefinitions(isDatabaseAvailable)
    atprotoExternalQuotaDefinitions(isDatabaseAvailable)
}

private fun Module.atprotoIdentityCoreDefinitions() {
    single { AtprotoIdentityConfig.fromEnvironment() }
    single { BlueskyMigrationConfig.fromEnvironment() }
    single {
        OAuthConfig
            .fromEnvironment(defaultIssuer = get<AtprotoIdentityConfig>().pdsServiceEndpoint)
            .copy(
                passkeySignInEnabled = OAuthConfig.passkeySignInEnabledFromEnvironment(),
                trustedClientIds = OAuthConfig.trustedClientIdsFromEnvironment(),
            )
    }
    // Calls to the PLC directory, relays and transcription give up instead of holding a request.
    single {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = OUTBOUND_CONNECT_TIMEOUT_MILLIS
                requestTimeoutMillis = OUTBOUND_REQUEST_TIMEOUT_MILLIS
                socketTimeoutMillis = OUTBOUND_REQUEST_TIMEOUT_MILLIS
            }
        }
    }
    single {
        SigningKeyService(
            repository = get(),
            encryptionKeySeed = AtprotoSigningKeyKek.resolve(),
            decryptOnlyEncryptionKeySeeds = listOfNotNull(AtprotoSigningKeyKekDecryptOnly.resolve()),
        )
    }
    single {
        PlcIdentityService(
            signingKeyService = get(),
            config = get(),
            hostedPlcOperationRepository = get(),
            plcDirectoryClient =
                get<AtprotoIdentityConfig>()
                    .takeIf(AtprotoIdentityConfig::publishHostedPlcOperations)
                    ?.let { config ->
                        KtorPlcDirectoryClient(
                            httpClient = get(),
                            baseUrl = config.normalizedPlcDirectoryUrl,
                        )
                    },
        )
    }
    single {
        AtprotoIdentityService(
            accountRepository = get(),
            signingKeyService = get(),
            config = get(),
            plcIdentityService = get(),
        )
    }
}

private fun Module.atprotoOAuthStoreDefinitions(isDatabaseAvailable: Boolean) {
    single<OAuthSigningKeyRepository> {
        if (isDatabaseAvailable) PostgreSQLOAuthSigningKeyRepository() else InMemoryOAuthSigningKeyRepository()
    }
    single {
        OAuthKeyService(
            repository = get(),
            encryptionKeySeed = AtprotoSigningKeyKek.resolve(),
            decryptOnlyEncryptionKeySeeds = listOfNotNull(AtprotoSigningKeyKekDecryptOnly.resolve()),
            rotationPolicy = OAuthKeyRotationPolicy.fromEnvironment(),
        )
    }
    single { OAuthNonceService(sharedSecret = AtprotoSessionSecret.resolve()) }
    single<OAuthReplayStore> {
        if (isDatabaseAvailable) PostgreSQLOAuthReplayStore() else InMemoryOAuthReplayStore()
    }
    single { OAuthDpopVerifier(usedProofs = get()) }
    single<OAuthRuntimeStateRepository> {
        if (isDatabaseAvailable) {
            PostgreSQLOAuthRuntimeStateRepository()
        } else {
            InMemoryOAuthRuntimeStateRepository()
        }
    }
    single { OAuthAccessTokenService(config = get(), keyService = get()) }
    single {
        val config: OAuthConfig = get()
        OAuthAuthorizationService(
            clientMetadataResolver = get(),
            dpopVerifier = get(),
            accessTokenService = get(),
            nonceService = get(),
            authorizationServerIssuer = config.normalizedIssuer,
            runtimeStateRepository = get(),
            trustedClientIds = config.trustedClientIds,
            usedCodeChallenges = get(),
            permissionSetResolver = get(),
        )
    }
}

private fun Module.atprotoExternalQuotaDefinitions(isDatabaseAvailable: Boolean) {
    single<ExternalContentUsageStore> {
        if (isDatabaseAvailable) {
            PostgreSQLExternalContentUsageStore()
        } else {
            InMemoryExternalContentUsageStore()
        }
    }
    single { ExternalContentQuota.fromEnvironment(usageStore = get()) }
    single<OAuthPermissionSetResolver> {
        val production = RuntimeProfile.fromEnvironment().isProduction
        RemoteOAuthPermissionSetResolver(
            httpClient = if (production) JvmOAuthHttp.publicInternetClient() else get(),
        )
    }
    single {
        val production = RuntimeProfile.fromEnvironment().isProduction
        OAuthClientMetadataResolver(
            httpClient = if (production) JvmOAuthHttp.publicInternetClient() else get(),
            usedClientAssertions = get(),
            allowLoopbackClients = !production,
        )
    }
}
