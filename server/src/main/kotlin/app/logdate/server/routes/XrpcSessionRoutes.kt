package app.logdate.server.routes

import app.logdate.server.atproto.AtprotoInboundMigrationService
import app.logdate.server.logging.IdentityNotices
import app.logdate.server.ratelimit.RateLimitPolicy
import app.logdate.server.routes.docs.XrpcDocs
import io.github.aakira.napier.Napier
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import kotlinx.serialization.Serializable
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.CreateAccountRequest
import studio.hypertext.atproto.pds.EmptyPdsResponse
import studio.hypertext.atproto.pds.PdsErrorResponse
import studio.hypertext.atproto.pds.SessionInfoResponse
import studio.hypertext.atproto.syntax.Handle

internal fun Route.xrpcSessionRoutes(context: XrpcRouteContext) {
    registerXrpcResolveHandle(context)
    registerXrpcUpdateHandle(context)
    registerXrpcCreateAccount(context)
    registerXrpcCreateSession(context)
    registerXrpcGetSession(context)
    with(context) {
        xrpcServiceAuthRoutes(serviceAuth) { authenticateXrpc(allowAppPassword = true) }
        blueskyPreferencesRoutes(preferencesStore) { authenticateXrpc(allowAppPassword = true) }
        serviceProxy?.let { xrpcServiceProxyRoutes(it) { authenticateXrpc(allowAppPassword = true) } }
    }
    registerXrpcRefreshSession(context)
    registerXrpcDeleteSession(context)
    registerXrpcDescribeServer(context)
}

private fun Route.registerXrpcResolveHandle(context: XrpcRouteContext) {
    with(context) {
        get("/com.atproto.identity.resolveHandle", XrpcDocs.resolveHandle) {
            val handleValue =
                call.request.queryParameters["handle"]
                    ?.trim()
                    .orEmpty()
            if (handleValue.isBlank()) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse("InvalidRequest", "Handle is required"),
                )
                return@get
            }

            val result = identityService.resolveHandle(handleValue)
            // A failed lookup is an outage, not a missing handle: answering HandleNotFound would let
            // other apps treat a real account as nonexistent.
            result.exceptionOrNull()?.let { error ->
                Napier.e(IdentityNotices.HANDLE_RESOLUTION_FAILED, error)
                call.respond(
                    HttpStatusCode.InternalServerError,
                    PdsErrorResponse("InternalServerError", "Handle resolution failed"),
                )
                return@get
            }
            val resolved = result.getOrNull()
            if (resolved == null) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse("HandleNotFound", "Handle not found: ${handleValue.lowercase()}"),
                )
                return@get
            }

            call.respond(HttpStatusCode.OK, resolved)
        }
    }
}

private fun Route.registerXrpcUpdateHandle(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.identity.updateHandle", XrpcDocs.updateHandle) {
            val principal = call.authenticateXrpc() ?: return@post
            if (principal.oauth != null) return@post call.respondClosedToOAuthApps()
            val accounts =
                accountRepository ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Account repository is not configured"),
                )
            val input =
                try {
                    call.receive<UpdateHandleInput>()
                } catch (_: ContentTransformationException) {
                    call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid handle payload"))
                    return@post
                }
            val parsedHandle = Handle.parse(input.handle.trim()).getOrNull()
            if (parsedHandle == null) {
                call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid handle syntax"))
                return@post
            }
            val canonicalHandle = parsedHandle.value.lowercase()
            val currentAccount = principal.account
            if (currentAccount.handle?.lowercase() == canonicalHandle) {
                call.respond(HttpStatusCode.OK, EmptyPdsResponse())
                return@post
            }
            val existing = accounts.findByHandle(canonicalHandle)
            if (existing != null && existing.id != currentAccount.id) {
                call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Handle is already taken"))
                return@post
            }
            val updated =
                accounts.updateIdentityIfUnchanged(
                    expected = currentAccount,
                    updated = currentAccount.copy(handle = canonicalHandle),
                )
            if (updated == null) {
                call.respond(HttpStatusCode.Conflict, PdsErrorResponse("InvalidRequest", "Account identity changed concurrently"))
                return@post
            }
            call.respond(HttpStatusCode.OK, EmptyPdsResponse())
        }
    }
}

private fun Route.registerXrpcCreateAccount(context: XrpcRouteContext) {
    with(context) {
        // Password-only signup is always rejected; only service-auth inbound migration is accepted when enabled.
        post("/com.atproto.server.createAccount", { hidden = true }) {
            val migration = inboundMigration?.takeIf { it.isEnabled }
            val bearerToken =
                call.request
                    .header(HttpHeaders.Authorization)
                    ?.takeIf { it.startsWith("Bearer ") }
                    ?.removePrefix("Bearer ")
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
            if (migration == null || bearerToken == null) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse(
                        "InvalidRequest",
                        "Accounts cannot be created with a password. Create your account in the LogDate app.",
                    ),
                )
                return@post
            }
            val request =
                try {
                    call.receive<CreateAccountRequest>()
                } catch (_: ContentTransformationException) {
                    call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid createAccount payload."))
                    return@post
                }
            if (request.did.isNullOrBlank()) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse(
                        "InvalidRequest",
                        "Accounts cannot be created with a password. Create your account in the LogDate app.",
                    ),
                )
                return@post
            }
            call.response.headers.append(HttpHeaders.CacheControl, "no-store")
            when (val result = migration.createDeactivatedAccount(request, bearerToken)) {
                is AtprotoInboundMigrationService.Result.Created -> {
                    call.respond(HttpStatusCode.OK, result.session)
                }

                is AtprotoInboundMigrationService.Result.Rejected -> {
                    call.respond(HttpStatusCode.fromValue(result.statusCode), PdsErrorResponse(result.error, result.message))
                }
            }
        }
    }
}

private fun Route.registerXrpcCreateSession(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.server.createSession", { hidden = true }) {
            val login = appPasswordLogin
            if (login == null) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse("InvalidRequest", "Password sign-in is not supported. Sign in with a passkey."),
                )
                return@post
            }
            call.response.headers.append(HttpHeaders.CacheControl, "no-store")
            if (!passwordRateLimiter.allow(call.request.origin.remoteHost, RateLimitPolicy(maxRequests = 12, windowSeconds = 60))) {
                call.respond(HttpStatusCode.TooManyRequests, PdsErrorResponse("RateLimitExceeded", "Too many sign-in attempts."))
                return@post
            }
            val input =
                try {
                    call.receive<AppPasswordLoginInput>()
                } catch (_: ContentTransformationException) {
                    null
                }
            val identifier =
                input
                    ?.identifier
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.length in 1..255 }
            val session = if (identifier != null) login(identifier, input.password) else null
            if (session == null) {
                call.respond(HttpStatusCode.Unauthorized, PdsErrorResponse("AuthenticationRequired", "Invalid login"))
                return@post
            }
            call.respond(HttpStatusCode.OK, session)
        }
    }
}

private fun Route.registerXrpcGetSession(context: XrpcRouteContext) {
    with(context) {
        get("/com.atproto.server.getSession", XrpcDocs.getSession) {
            val sessions =
                sessionService ?: return@get call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Session service is not configured"),
                )
            if (call.request.header(HttpHeaders.Authorization)?.startsWith("DPoP ") == true) {
                val account = (call.authenticateXrpc() ?: return@get).account
                call.respond(
                    HttpStatusCode.OK,
                    SessionInfoResponse(
                        handle = requireNotNull(account.handle),
                        did = AtprotoDid.require(requireNotNull(account.did)),
                        didDoc = identityService.documentFor(account),
                        active = account.isActive,
                    ),
                )
                return@get
            }
            val bearerToken = call.requireBearerToken() ?: return@get
            val result = sessions.getSession(bearerToken)
            val session = result.getOrNull()
            if (session == null) {
                call.respondForSessionError(result.exceptionOrNull())
                return@get
            }
            call.respond(HttpStatusCode.OK, session)
        }
    }
}

private fun Route.registerXrpcRefreshSession(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.server.refreshSession", XrpcDocs.refreshSession) {
            val sessions =
                sessionService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Session service is not configured"),
                )
            val bearerToken = call.requireBearerToken() ?: return@post
            val result = sessions.refreshSession(bearerToken)
            val session = result.getOrNull()
            if (session == null) {
                call.respondForSessionError(result.exceptionOrNull())
                return@post
            }
            call.respond(HttpStatusCode.OK, session)
        }
    }
}

private fun Route.registerXrpcDeleteSession(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.server.deleteSession", XrpcDocs.deleteSession) {
            val sessions =
                sessionService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Session service is not configured"),
                )
            val bearerToken = call.requireBearerToken() ?: return@post
            val result = sessions.deleteSession(bearerToken)
            if (result.isFailure) {
                call.respondForSessionError(result.exceptionOrNull())
                return@post
            }
            call.respond(HttpStatusCode.OK, EmptyPdsResponse())
        }
    }
}

private fun Route.registerXrpcDescribeServer(context: XrpcRouteContext) {
    with(context) {
        get("/com.atproto.server.describeServer", XrpcDocs.describeServer) {
            val response =
                discoveryService?.describeServer()
                    ?: studio.hypertext.atproto.pds.DescribeServerResponse(
                        did = identityService.config.serverDid,
                        availableUserDomains = listOf(identityService.config.normalizedHandleDomain),
                        inviteCodeRequired = false,
                        phoneVerificationRequired = false,
                    )
            call.respond(HttpStatusCode.OK, response)
        }
    }
}

@Serializable
private class AppPasswordLoginInput(
    val identifier: String,
    val password: String,
)
