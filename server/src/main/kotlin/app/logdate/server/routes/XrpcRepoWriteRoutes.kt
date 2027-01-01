@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.identity.adoption.withAccountWriteOrigin
import app.logdate.server.oauth.ExternalContentQuota
import app.logdate.server.oauth.OAuthRepoAction
import app.logdate.server.routes.docs.XrpcRepoWriteDocs
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import studio.hypertext.atproto.pds.ApplyWriteOp
import studio.hypertext.atproto.pds.ApplyWritesRequest
import studio.hypertext.atproto.pds.CreateRecordRequest
import studio.hypertext.atproto.pds.DeleteRecordRequest
import studio.hypertext.atproto.pds.PdsErrorResponse
import studio.hypertext.atproto.pds.PutRecordRequest

internal fun Route.xrpcRepoWriteRoutes(context: XrpcRouteContext) {
    registerXrpcCreateRecord(context)
    registerXrpcPutRecord(context)
    registerXrpcDeleteRecord(context)
    registerXrpcApplyWrites(context)
}

private fun Route.registerXrpcCreateRecord(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.repo.createRecord", XrpcRepoWriteDocs.createRecord) {
            val repoApi =
                repoService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Repo service is not configured"),
                )
            val principal =
                call.requireAuthenticatedAccount(
                    identityService = identityService,
                    accountRepository = accountRepository,
                    tokenService = tokenService,
                    atprotoSessionTokenService = atprotoSessionTokenService,
                    oauthAccessTokenService = oauthAccessTokenService,
                    oauthDpopVerifier = oauthDpopVerifier,
                    oauthNonceService = oauthNonceService,
                    publicOrigin = publicOrigin,
                ) ?: return@post
            val wireRequest = call.receive<CreateRecordInput>()
            if (!call.allowOAuthWrite(principal, wireRequest.collection.toString(), openCollections, OAuthRepoAction.CREATE)) return@post
            val repo =
                resolveRepoDid(identityService, wireRequest.repo)
                    ?: return@post call.respond(
                        HttpStatusCode.BadRequest,
                        PdsErrorResponse("InvalidRequest", "Invalid repo"),
                    )
            if (!ownsRepo(principal.account, wireRequest.repo)) {
                call.respond(HttpStatusCode.Forbidden, PdsErrorResponse("RepoMismatch", "Authenticated account does not own repo"))
                return@post
            }
            val reservedBytes =
                call.reserveExternalContent(principal, externalContentQuota, encodedByteSize(wireRequest.record)) ?: return@post
            val request =
                CreateRecordRequest(
                    repo = repo,
                    collection = wireRequest.collection,
                    record = wireRequest.record,
                    recordKey = wireRequest.recordKey,
                    validate = wireRequest.validate,
                    swapCommit = wireRequest.swapCommit,
                )

            val result =
                withAccountWriteOrigin(principal.account.id) { repoApi.createRecord(request) }
            val writeResult = result.getOrNull()
            if (writeResult != null) {
                call.respond(HttpStatusCode.OK, writeResult)
                return@post
            }
            releaseExternalContent(principal, externalContentQuota, reservedBytes)

            call.respondForRepoError(result.exceptionOrNull())
        }
    }
}

private fun Route.registerXrpcPutRecord(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.repo.putRecord", XrpcRepoWriteDocs.putRecord) {
            val repoApi =
                repoService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Repo service is not configured"),
                )
            val principal =
                call.requireAuthenticatedAccount(
                    identityService = identityService,
                    accountRepository = accountRepository,
                    tokenService = tokenService,
                    atprotoSessionTokenService = atprotoSessionTokenService,
                    oauthAccessTokenService = oauthAccessTokenService,
                    oauthDpopVerifier = oauthDpopVerifier,
                    oauthNonceService = oauthNonceService,
                    publicOrigin = publicOrigin,
                ) ?: return@post
            val wireRequest = call.receive<PutRecordInput>()
            if (!call.allowOAuthWrite(principal, wireRequest.collection.toString(), openCollections, OAuthRepoAction.UPDATE)) return@post
            val repo =
                resolveRepoDid(identityService, wireRequest.repo)
                    ?: return@post call.respond(
                        HttpStatusCode.BadRequest,
                        PdsErrorResponse("InvalidRequest", "Invalid repo"),
                    )
            if (!ownsRepo(principal.account, wireRequest.repo)) {
                call.respond(HttpStatusCode.Forbidden, PdsErrorResponse("RepoMismatch", "Authenticated account does not own repo"))
                return@post
            }
            val reservedBytes =
                call.reserveExternalContent(principal, externalContentQuota, encodedByteSize(wireRequest.record)) ?: return@post
            val request =
                PutRecordRequest(
                    repo = repo,
                    collection = wireRequest.collection,
                    recordKey = wireRequest.recordKey,
                    record = wireRequest.record,
                    validate = wireRequest.validate,
                    swapRecord = wireRequest.swapRecord,
                    swapCommit = wireRequest.swapCommit,
                )

            val result = withAccountWriteOrigin(principal.account.id) { repoApi.putRecord(request) }
            val writeResult = result.getOrNull()
            if (writeResult != null) {
                call.respond(HttpStatusCode.OK, writeResult)
                return@post
            }
            releaseExternalContent(principal, externalContentQuota, reservedBytes)

            call.respondForRepoError(result.exceptionOrNull())
        }
    }
}

private fun Route.registerXrpcDeleteRecord(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.repo.deleteRecord", XrpcRepoWriteDocs.deleteRecord) {
            val repoApi =
                repoService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Repo service is not configured"),
                )
            val principal =
                call.requireAuthenticatedAccount(
                    identityService = identityService,
                    accountRepository = accountRepository,
                    tokenService = tokenService,
                    atprotoSessionTokenService = atprotoSessionTokenService,
                    oauthAccessTokenService = oauthAccessTokenService,
                    oauthDpopVerifier = oauthDpopVerifier,
                    oauthNonceService = oauthNonceService,
                    publicOrigin = publicOrigin,
                ) ?: return@post
            val wireRequest = call.receive<DeleteRecordInput>()
            if (!call.allowOAuthWrite(principal, wireRequest.collection.toString(), openCollections, OAuthRepoAction.DELETE)) return@post
            val repo =
                resolveRepoDid(identityService, wireRequest.repo)
                    ?: return@post call.respond(
                        HttpStatusCode.BadRequest,
                        PdsErrorResponse("InvalidRequest", "Invalid repo"),
                    )
            if (!ownsRepo(principal.account, wireRequest.repo)) {
                call.respond(HttpStatusCode.Forbidden, PdsErrorResponse("RepoMismatch", "Authenticated account does not own repo"))
                return@post
            }
            val request =
                DeleteRecordRequest(
                    repo = repo,
                    collection = wireRequest.collection,
                    recordKey = wireRequest.recordKey,
                    swapRecord = wireRequest.swapRecord,
                    swapCommit = wireRequest.swapCommit,
                )

            val result = withAccountWriteOrigin(principal.account.id) { repoApi.deleteRecordWithCommit(request) }
            val deleted = result.getOrNull()
            if (deleted != null) {
                call.respond(HttpStatusCode.OK, deleted)
                return@post
            }

            call.respondForRepoError(result.exceptionOrNull())
        }
    }
}

private fun Route.registerXrpcApplyWrites(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.repo.applyWrites", XrpcRepoWriteDocs.applyWrites) {
            val repoApi =
                repoService ?: return@post call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Repo service is not configured"),
                )
            val principal =
                call.requireAuthenticatedAccount(
                    identityService = identityService,
                    accountRepository = accountRepository,
                    tokenService = tokenService,
                    atprotoSessionTokenService = atprotoSessionTokenService,
                    oauthAccessTokenService = oauthAccessTokenService,
                    oauthDpopVerifier = oauthDpopVerifier,
                    oauthNonceService = oauthNonceService,
                    publicOrigin = publicOrigin,
                ) ?: return@post
            val wireRequest = call.receive<ApplyWritesInput>()
            // Authorize every write before applying any mutation so a forbidden op cannot leak partial state.
            if (!call.allowApplyWrites(principal, wireRequest.writes, openCollections)) return@post
            val repo =
                resolveRepoDid(identityService, wireRequest.repo)
                    ?: return@post call.respond(
                        HttpStatusCode.BadRequest,
                        PdsErrorResponse("InvalidRequest", "Invalid repo"),
                    )
            if (!ownsRepo(principal.account, wireRequest.repo)) {
                call.respond(HttpStatusCode.Forbidden, PdsErrorResponse("RepoMismatch", "Authenticated account does not own repo"))
                return@post
            }
            val batchBytes = applyWritesByteSize(wireRequest.writes)
            val reservedBytes = call.reserveExternalContent(principal, externalContentQuota, batchBytes) ?: return@post
            val request =
                ApplyWritesRequest(
                    repo = repo,
                    writes = wireRequest.writes,
                    validate = wireRequest.validate,
                    swapCommit = wireRequest.swapCommit,
                )
            val result = withAccountWriteOrigin(principal.account.id) { repoApi.applyWrites(request) }
            val response = result.getOrNull()
            if (response != null) {
                call.respond(HttpStatusCode.OK, response)
                return@post
            }
            releaseExternalContent(principal, externalContentQuota, reservedBytes)

            call.respondForRepoError(result.exceptionOrNull())
        }
    }
}

private val externalSizeJson = Json

private fun applyWritesByteSize(writes: List<ApplyWriteOp>): Long =
    writes.sumOf { write ->
        when (write) {
            is ApplyWriteOp.Create -> encodedByteSize(write.value)
            is ApplyWriteOp.Update -> encodedByteSize(write.value)
            is ApplyWriteOp.Delete -> 0L
        }
    }

private suspend fun ApplicationCall.allowApplyWrites(
    principal: XrpcPrincipal,
    writes: List<ApplyWriteOp>,
    openCollections: Set<String>,
): Boolean {
    for (write in writes) {
        val action =
            when (write) {
                is ApplyWriteOp.Create -> OAuthRepoAction.CREATE
                is ApplyWriteOp.Update -> OAuthRepoAction.UPDATE
                is ApplyWriteOp.Delete -> OAuthRepoAction.DELETE
            }
        if (!allowOAuthWrite(principal, write.collection.toString(), openCollections, action)) {
            return false
        }
    }
    return true
}

private fun encodedByteSize(record: JsonObject): Long =
    externalSizeJson
        .encodeToString(record)
        .encodeToByteArray()
        .size
        .toLong()

internal suspend fun ApplicationCall.reserveExternalContent(
    principal: XrpcPrincipal,
    quota: ExternalContentQuota,
    bytes: Long,
): Long? {
    if (principal.oauth == null) return 0L
    val subjectDid = principal.account.did ?: return 0L
    if (quota.tryReserve(subjectDid, bytes)) return bytes
    respond(
        HttpStatusCode.PayloadTooLarge,
        PdsErrorResponse(
            "ExternalStorageLimitExceeded",
            "External app storage limit (${quota.maxBytesPerAccount} bytes) would be exceeded",
        ),
    )
    return null
}

internal suspend fun releaseExternalContent(
    principal: XrpcPrincipal,
    quota: ExternalContentQuota,
    reservedBytes: Long,
) {
    if (principal.oauth == null || reservedBytes <= 0L) return
    val subjectDid = principal.account.did ?: return
    quota.release(subjectDid, reservedBytes)
}
