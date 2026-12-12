package app.logdate.server.di

import app.logdate.server.database.PostgreSQLPasskeyChallengeRepository
import app.logdate.server.database.PostgreSQLPasskeyRepository
import app.logdate.server.database.PostgreSQLRestoreCredentialRepository
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.oauth.OAuthConfig
import app.logdate.server.passkeys.InMemoryPasskeyRepository
import app.logdate.server.passkeys.InMemoryRestoreCredentialRepository
import app.logdate.server.passkeys.PasskeyChallengeRepository
import app.logdate.server.passkeys.PasskeyRepository
import app.logdate.server.passkeys.RestoreCredentialRepository
import app.logdate.server.passkeys.RestoreCredentialService
import app.logdate.server.passkeys.WebAuthnConfig
import app.logdate.server.passkeys.WebAuthnPasskeyService
import app.logdate.server.routes.AssetLinksConfig
import org.koin.core.module.Module

internal fun Module.passkeyServices(isDatabaseAvailable: Boolean) {
    if (isDatabaseAvailable) {
        single<PasskeyChallengeRepository> { PostgreSQLPasskeyChallengeRepository() }
    }
    single<PasskeyRepository> {
        if (isDatabaseAvailable) PostgreSQLPasskeyRepository() else InMemoryPasskeyRepository()
    }

    single<RestoreCredentialRepository> {
        if (isDatabaseAvailable) PostgreSQLRestoreCredentialRepository() else InMemoryRestoreCredentialRepository()
    }

    single {
        val config = WebAuthnConfig.fromEnvironment(serverOrigin = get<AtprotoIdentityConfig>().pdsServiceEndpoint)
        // The browser authorization page runs passkey ceremonies on the OAuth issuer's origin, so
        // verification has to accept it whenever the page is on.
        val oauthConfig: OAuthConfig = get()
        val pageOrigin = oauthConfig.passkeySignInOrigin(config.relyingPartyId)
        if (oauthConfig.passkeySignInEnabled &&
            pageOrigin != null
        ) {
            config.copy(origins = config.origins + pageOrigin)
        } else {
            config
        }
    }
    single { AssetLinksConfig.fromEnvironment() }
    single {
        val webAuthnConfig: WebAuthnConfig = get()
        WebAuthnPasskeyService(
            passkeyRepository = get(),
            relyingPartyId = webAuthnConfig.relyingPartyId,
            relyingPartyName = webAuthnConfig.relyingPartyName,
            origins = webAuthnConfig.origins,
            challengeRepository = if (isDatabaseAvailable) get<PasskeyChallengeRepository>() else null,
        )
    }
    single {
        val webAuthnConfig: WebAuthnConfig = get()
        RestoreCredentialService(
            restoreCredentialRepository = get(),
            relyingPartyId = webAuthnConfig.relyingPartyId,
            relyingPartyName = webAuthnConfig.relyingPartyName,
            origins = webAuthnConfig.origins,
            challengeRepository = if (isDatabaseAvailable) get<PasskeyChallengeRepository>() else null,
        )
    }
}
