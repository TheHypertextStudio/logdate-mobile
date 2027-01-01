package app.logdate.server.routes

import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.TokenService
import app.logdate.server.oauth.OAuthAuthorizationService
import app.logdate.server.routes.docs.ConnectedAppsDocs
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class ConnectedAppData(
    val clientId: String,
    val clientName: String,
    val scope: String,
    val grantedAt: String,
    val expiresAt: String,
    val sessionCount: Int,
    val clientLogoUri: String? = null,
)

@Serializable
data class ConnectedAppsResponse(
    val success: Boolean,
    val data: List<ConnectedAppData>,
)

@Serializable
data class RevokeConnectedAppRequest(
    val clientId: String,
)

@Serializable
data class RevokeConnectedAppData(
    val clientId: String,
    val revokedCount: Int,
)

@Serializable
data class RevokeConnectedAppResponse(
    val success: Boolean,
    val data: RevokeConnectedAppData,
)

@Serializable
data class RevokeAllConnectedAppsData(
    val revokedCount: Int,
)

@Serializable
data class RevokeAllConnectedAppsResponse(
    val success: Boolean,
    val data: RevokeAllConnectedAppsData,
)

/**
 * Owner-only management endpoints for third-party Atmosphere OAuth apps connected to an account.
 *
 * Authentication uses [resolveIdentityApiAccount], so OAuth DPoP proofs and third-party OAuth
 * access tokens can never list or revoke connected apps.
 */
internal fun Route.connectedAppsRoutes(
    accountRepository: AccountRepository,
    tokenService: TokenService,
    oauthAuthorizationService: OAuthAuthorizationService?,
) {
    route("/apps") {
        get("", ConnectedAppsDocs.listApps) {
            handleListConnectedApps(call, accountRepository, tokenService, oauthAuthorizationService)
        }

        post("/revoke", ConnectedAppsDocs.revokeApp) {
            handleRevokeConnectedApp(call, accountRepository, tokenService, oauthAuthorizationService)
        }

        post("/revoke-all", ConnectedAppsDocs.revokeAllApps) {
            handleRevokeAllConnectedApps(call, accountRepository, tokenService, oauthAuthorizationService)
        }
    }
}

private suspend fun handleListConnectedApps(
    call: ApplicationCall,
    accountRepository: AccountRepository,
    tokenService: TokenService,
    oauthAuthorizationService: OAuthAuthorizationService?,
) {
    val account = resolveIdentityApiAccount(call, accountRepository, tokenService) ?: return
    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
    val service = oauthAuthorizationService ?: return call.connectedAppsUnavailable()
    val apps =
        account.did
            ?.let { service.listActiveGrantsForSubject(it) }
            .orEmpty()
            .map { grant ->
                ConnectedAppData(
                    clientId = grant.clientId,
                    clientName = grant.clientName,
                    scope = grant.scope,
                    grantedAt = grant.grantedAt.toString(),
                    expiresAt = grant.expiresAt.toString(),
                    sessionCount = grant.sessionCount,
                    clientLogoUri = grant.clientLogoUri,
                )
            }
    call.respond(HttpStatusCode.OK, ConnectedAppsResponse(success = true, data = apps))
}

private suspend fun handleRevokeConnectedApp(
    call: ApplicationCall,
    accountRepository: AccountRepository,
    tokenService: TokenService,
    oauthAuthorizationService: OAuthAuthorizationService?,
) {
    val account = resolveIdentityApiAccount(call, accountRepository, tokenService) ?: return
    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
    val service = oauthAuthorizationService ?: return call.connectedAppsUnavailable()
    val request =
        runCatching { call.receive<RevokeConnectedAppRequest>() }.getOrElse {
            return call.respondIdentityApiError(
                HttpStatusCode.BadRequest,
                "INVALID_REQUEST",
                "clientId is required",
            )
        }
    val clientId = request.clientId.trim()
    if (clientId.isEmpty()) {
        return call.respondIdentityApiError(
            HttpStatusCode.BadRequest,
            "CLIENT_ID_REQUIRED",
            "clientId is required",
        )
    }
    val revokedCount = account.did?.let { service.revokeClientForSubject(it, clientId) } ?: 0
    call.respond(
        HttpStatusCode.OK,
        RevokeConnectedAppResponse(
            success = true,
            data = RevokeConnectedAppData(clientId = clientId, revokedCount = revokedCount),
        ),
    )
}

private suspend fun handleRevokeAllConnectedApps(
    call: ApplicationCall,
    accountRepository: AccountRepository,
    tokenService: TokenService,
    oauthAuthorizationService: OAuthAuthorizationService?,
) {
    val account = resolveIdentityApiAccount(call, accountRepository, tokenService) ?: return
    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
    val service = oauthAuthorizationService ?: return call.connectedAppsUnavailable()
    val revokedCount = account.did?.let { service.revokeAllForSubject(it) } ?: 0
    call.respond(
        HttpStatusCode.OK,
        RevokeAllConnectedAppsResponse(
            success = true,
            data = RevokeAllConnectedAppsData(revokedCount = revokedCount),
        ),
    )
}

private suspend fun ApplicationCall.connectedAppsUnavailable() =
    respondIdentityApiError(
        HttpStatusCode.NotImplemented,
        "CONNECTED_APPS_UNAVAILABLE",
        "Connected app management is unavailable on this server.",
    )
