package app.logdate.server.identity

import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.TokenService
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.config.RuntimeProfile
import app.logdate.server.database.AtprotoAppPasswordStore
import app.logdate.server.database.DatabaseConfig
import app.logdate.server.database.PlcPublicationWrites
import app.logdate.server.passkeys.WebAuthnPasskeyService
import app.logdate.server.routes.atprotoAppPasswordRoutes
import app.logdate.server.routes.plcPublicationRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.koin.ktor.ext.inject
import studio.hypertext.atproto.crypto.EcKeySupport
import studio.hypertext.atproto.plc.KtorPlcDirectoryClient

/**
 * Production opt-in PLC publication configuration.
 *
 * Keeps automatic bulk publishing (`ATPROTO_PLC_PUBLISH_ENABLED`) hard-blocked while allowing
 * explicitly opted-in, beta-granted accounts to publish their DID after recovery-key setup,
 * fresh passkey confirmation, and directory readback.
 */
internal data class PlcPublicationOptInConfig(
    val directoryUrl: String,
    val serverRotationDidKey: String,
) {
    companion object {
        const val ENABLED_ENV = "LOGDATE_PLC_OPT_IN_PUBLICATION_ENABLED"
        const val ROTATION_KEY_ENV = "ATPROTO_PLC_SERVER_ROTATION_KEY"
        const val DIRECTORY_URL_ENV = "ATPROTO_PLC_DIRECTORY_URL"

        fun fromEnvironment(
            readEnv: (String) -> String? = System::getenv,
            profile: RuntimeProfile = RuntimeProfile.fromEnvironment(readEnv),
        ): PlcPublicationOptInConfig? {
            when (readEnv(ENABLED_ENV)?.trim()?.lowercase()) {
                null, "", "false" -> return null
                "true" -> Unit
                else -> throw IllegalArgumentException("$ENABLED_ENV must be true or false")
            }
            require(readEnv("LOGDATE_PLC_PUBLICATION_REHEARSAL") != "true") {
                "$ENABLED_ENV cannot be combined with LOGDATE_PLC_PUBLICATION_REHEARSAL"
            }
            require(readEnv("ATPROTO_PLC_PUBLISH_ENABLED")?.trim()?.equals("true", ignoreCase = true) != true) {
                "Automatic bulk PLC publication is disabled for the server"
            }
            val directoryUrl =
                readEnv(DIRECTORY_URL_ENV)
                    ?.trim()
                    .orEmpty()
                    .ifBlank { PUBLIC_PLC_DIRECTORY_URL }
                    .removeSuffix("/")
            require(isAcceptableServiceEndpoint(directoryUrl, profile)) {
                "$DIRECTORY_URL_ENV must use https (or loopback outside production)"
            }
            val key = readEnv(ROTATION_KEY_ENV)?.trim().orEmpty()
            require(
                key.startsWith("did:key:") &&
                    runCatching { EcKeySupport.decodePublicKey(key.removePrefix("did:key:")) }.isSuccess,
            ) {
                "$ROTATION_KEY_ENV must be a valid did:key EC public key"
            }
            return PlcPublicationOptInConfig(
                directoryUrl = directoryUrl,
                serverRotationDidKey = key,
            )
        }
    }
}

/**
 * Installs opt-in PLC publication routes and maintenance worker.
 *
 * - When `LOGDATE_PLC_PUBLICATION_REHEARSAL=true`, delegates to the loopback rehearsal harness.
 * - When `LOGDATE_PLC_OPT_IN_PUBLICATION_ENABLED=true`, enables beta-gated per-account consent
 *   and publication against the configured PLC directory.
 * - Otherwise mounts `/api/v1/identity/publication*` returning `501 PUBLICATION_UNAVAILABLE`.
 */
internal fun Application.installPlcPublication(isDatabaseAvailable: Boolean): AtprotoAppPasswordStore? {
    if (System.getenv("LOGDATE_PLC_PUBLICATION_REHEARSAL") == "true") {
        val rehearsalStore = installPlcPublicationRehearsal(isDatabaseAvailable)
        require(rehearsalStore != null) {
            "Publication rehearsal requires a disposable local database, strict passkeys, a loopback directory, and no relays"
        }
        return rehearsalStore
    }

    val accounts by inject<AccountRepository>()
    val tokens by inject<TokenService>()
    val webAuthn by inject<WebAuthnPasskeyService>()
    val betaAccess by inject<AccountBetaAccessService>()
    val config = PlcPublicationOptInConfig.fromEnvironment()
    val consent = if (config != null && isDatabaseAvailable) startOptInPlcPublication(config, accounts, webAuthn, betaAccess) else null
    val source = DatabaseConfig.initializedDataSource
    val store = if (consent != null && source != null) AtprotoAppPasswordStore(source) else null

    routing {
        route("/api/v1") {
            plcPublicationRoutes(accounts, tokens, consent)
            if (store != null) {
                atprotoAppPasswordRoutes(
                    accounts = accounts,
                    tokens = tokens,
                    store = store,
                    passkeys = PlcPublicationPasskey(webAuthn, purpose = "app_password"),
                    betaAccess = betaAccess,
                )
            }
        }
    }
    return store
}

private fun Application.startOptInPlcPublication(
    config: PlcPublicationOptInConfig,
    accounts: AccountRepository,
    webAuthn: WebAuthnPasskeyService,
    betaAccess: AccountBetaAccessService,
): PlcPublicationConsent {
    val source =
        requireNotNull(DatabaseConfig.initializedDataSource) {
            "Opt-in PLC publication requires an initialized PostgreSQL database"
        }
    val hostedOperations by inject<HostedPlcOperationRepository>()
    val signingKeys by inject<SigningKeyService>()
    val identityConfig by inject<AtprotoIdentityConfig>()
    require(webAuthn.strictVerificationEnabled) { "Opt-in PLC publication requires strict passkey verification" }
    require(!identityConfig.publishHostedPlcOperations) { "Automatic bulk PLC publication is disabled" }

    val http =
        HttpClient(OkHttp) {
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000L
                requestTimeoutMillis = 15_000L
                socketTimeoutMillis = 15_000L
            }
        }
    val consent =
        PlcPublicationConsent(
            accounts = accounts,
            hostedOperations = hostedOperations,
            writes = PlcPublicationWrites(source),
            passkeys = PlcPublicationPasskey(webAuthn),
            pdsEndpoint = identityConfig.pdsServiceEndpoint,
            serverRotationDidKey = config.serverRotationDidKey,
            signingKeys = signingKeys,
            betaAccess = betaAccess,
        )
    val directory = KtorPlcDirectoryClient(http, config.directoryUrl)
    installPlcPublicationMaintenance(consent, PlcPublicationWorker(directory))
    monitor.subscribe(ApplicationStopped) { http.close() }
    return consent
}
