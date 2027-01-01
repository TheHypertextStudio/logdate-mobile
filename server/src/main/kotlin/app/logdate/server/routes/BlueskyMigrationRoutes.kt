@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.atproto.migration.BlueskyMigrationCompleteRequest
import app.logdate.server.atproto.migration.BlueskyMigrationCompleteResponse
import app.logdate.server.atproto.migration.BlueskyMigrationInspectRequest
import app.logdate.server.atproto.migration.BlueskyMigrationInspectResponse
import app.logdate.server.atproto.migration.BlueskyMigrationService
import app.logdate.server.atproto.migration.BlueskyMigrationStageRequest
import app.logdate.server.atproto.migration.BlueskyMigrationStageResponse
import app.logdate.server.atproto.migration.BlueskyMigrationStatusData
import app.logdate.server.atproto.migration.BlueskyMigrationStatusResponse
import app.logdate.server.atproto.migration.MigrationAuthFailedException
import app.logdate.server.atproto.migration.MigrationConfirmationFailedException
import app.logdate.server.atproto.migration.MigrationConflictException
import app.logdate.server.atproto.migration.MigrationException
import app.logdate.server.atproto.migration.MigrationNotFoundException
import app.logdate.server.atproto.migration.MigrationQuotaExceededException
import app.logdate.server.atproto.migration.MigrationUpstreamException
import app.logdate.server.atproto.migration.MigrationValidationException
import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.TokenService
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.routes.docs.BlueskyMigrationDocs
import io.github.aakira.napier.Napier
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlin.uuid.ExperimentalUuidApi

/**
 * Guided Atmosphere PDS-to-LogDate migration REST API mounted under `/api/v1/identity/migration`.
 *
 * Supports migrating from Bluesky, photo-sharing apps, or any AT Protocol PDS. Every endpoint
 * requires owner-only LogDate auth, the global `LOGDATE_ATPROTO_MIGRATION_ENABLED` flag, and an
 * active `atproto_account_migration` account beta grant.
 */
internal fun Route.blueskyMigrationRoutes(
    accounts: AccountRepository,
    tokens: TokenService,
    migrationService: BlueskyMigrationService?,
    betaAccess: AccountBetaAccessService?,
) {
    val gate = BlueskyMigrationGate(accounts, tokens, migrationService, betaAccess)
    route("/identity/migration") {
        registerInspectRoute(gate)
        registerStageRoute(gate)
        registerCompleteRoute(gate)
        registerStatusRoutes(gate)
    }
}

private fun Route.registerInspectRoute(gate: BlueskyMigrationGate) {
    post("/inspect", BlueskyMigrationDocs.inspect) {
        val (account, service) = gate.authorize(call) ?: return@post
        call.handleMigrationFailures {
            val request = call.receiveMigrationBody<BlueskyMigrationInspectRequest>("Invalid migration inspect payload")
            call.respond(HttpStatusCode.OK, BlueskyMigrationInspectResponse(data = service.inspect(account, request)))
        }
    }
}

private fun Route.registerStageRoute(gate: BlueskyMigrationGate) {
    post("/stage", BlueskyMigrationDocs.stage) {
        val (account, service) = gate.authorize(call) ?: return@post
        call.handleMigrationFailures {
            val request = call.receiveMigrationBody<BlueskyMigrationStageRequest>("Invalid migration stage payload")
            call.respond(HttpStatusCode.OK, BlueskyMigrationStageResponse(data = service.stage(account, request)))
        }
    }
}

private fun Route.registerCompleteRoute(gate: BlueskyMigrationGate) {
    post("/complete", BlueskyMigrationDocs.complete) {
        val (account, service) = gate.authorize(call) ?: return@post
        call.handleMigrationFailures {
            val request = call.receiveMigrationBody<BlueskyMigrationCompleteRequest>("Invalid migration completion payload")
            call.respond(HttpStatusCode.OK, BlueskyMigrationCompleteResponse(data = service.complete(account, request)))
        }
    }
}

private fun Route.registerStatusRoutes(gate: BlueskyMigrationGate) {
    get("/status", BlueskyMigrationDocs.status) {
        val (account, service) = gate.authorize(call) ?: return@get
        val migrationId =
            call.request.queryParameters["migrationId"]
                ?.trim()
                ?.takeIf(String::isNotEmpty)
        call.respondMigrationStatus(service.status(account, migrationId))
    }
    get("/{migrationId}", BlueskyMigrationDocs.statusById) {
        val (account, service) = gate.authorize(call) ?: return@get
        val migrationId =
            call.parameters["migrationId"]?.trim()?.takeIf(String::isNotEmpty)
                ?: return@get call.respondIdentityApiError(
                    HttpStatusCode.BadRequest,
                    "MIGRATION_INVALID_REQUEST",
                    "Migration ID is required.",
                )
        call.respondMigrationStatus(service.status(account, migrationId))
    }
}

private suspend inline fun <reified T : Any> ApplicationCall.receiveMigrationBody(errorMessage: String): T =
    try {
        receive()
    } catch (_: ContentTransformationException) {
        throw MigrationValidationException(errorMessage)
    } catch (_: BadRequestException) {
        throw MigrationValidationException(errorMessage)
    } catch (_: SerializationException) {
        throw MigrationValidationException(errorMessage)
    }

private suspend fun ApplicationCall.respondMigrationStatus(status: BlueskyMigrationStatusData?) {
    if (status == null) {
        respondIdentityApiError(
            HttpStatusCode.NotFound,
            "MIGRATION_NOT_FOUND",
            "Migration session was not found or has expired.",
        )
        return
    }
    respond(HttpStatusCode.OK, BlueskyMigrationStatusResponse(data = status))
}

private class BlueskyMigrationGate(
    private val accounts: AccountRepository,
    private val tokens: TokenService,
    private val service: BlueskyMigrationService?,
    private val betaAccess: AccountBetaAccessService?,
) {
    suspend fun authorize(call: ApplicationCall): Pair<Account, BlueskyMigrationService>? {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val account = resolveIdentityApiAccount(call, accounts, tokens) ?: return null
        val configured = service?.takeIf { it.config.enabled }
        if (configured == null) {
            call.respondIdentityApiError(
                HttpStatusCode.NotImplemented,
                "MIGRATION_UNAVAILABLE",
                "AT Protocol account migration is unavailable on this server.",
            )
            return null
        }
        val allowed = betaAccess?.isBlueskyMigrationAllowed(account.id, configured.config.enabled) == true
        if (!allowed) {
            call.respondIdentityApiError(
                HttpStatusCode.Forbidden,
                "MIGRATION_UNAVAILABLE",
                "AT Protocol account migration is not enabled for this account.",
            )
            return null
        }
        return account to configured
    }
}

private suspend fun ApplicationCall.handleMigrationFailures(block: suspend () -> Unit) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: MigrationException) {
        val status =
            when (error) {
                is MigrationValidationException -> HttpStatusCode.BadRequest
                is MigrationAuthFailedException -> HttpStatusCode.Unauthorized
                is MigrationConfirmationFailedException -> HttpStatusCode.Forbidden
                is MigrationNotFoundException -> HttpStatusCode.NotFound
                is MigrationConflictException -> HttpStatusCode.Conflict
                is MigrationQuotaExceededException -> HttpStatusCode.PayloadTooLarge
                is MigrationUpstreamException -> HttpStatusCode.BadGateway
            }
        respondIdentityApiError(status, error.code, error.message)
    } catch (error: Exception) {
        Napier.e("Unexpected AT Protocol account migration failure", error)
        respondIdentityApiError(HttpStatusCode.InternalServerError, "MIGRATION_FAILED", "Could not complete migration step.")
    }
}
