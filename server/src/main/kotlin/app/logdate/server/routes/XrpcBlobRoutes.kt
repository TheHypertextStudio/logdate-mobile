@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.identity.adoption.withAccountWriteOrigin
import app.logdate.server.routes.docs.XrpcRepoDocs
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.contentType
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.utils.io.readAvailable
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.GetBlobRequest
import studio.hypertext.atproto.pds.PdsErrorResponse
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.repo.Cid
import java.io.ByteArrayOutputStream

private const val UPLOAD_CHUNK_BYTES = 64 * 1024

internal fun Route.xrpcBlobRoutes(context: XrpcRouteContext) {
    registerXrpcUploadBlob(context)
    registerXrpcGetBlob(context)
}

private fun Route.registerXrpcUploadBlob(context: XrpcRouteContext) {
    with(context) {
        post("/com.atproto.repo.uploadBlob", XrpcRepoDocs.uploadBlob) {
            handleUploadBlob(call)
        }
    }
}

private suspend fun XrpcRouteContext.handleUploadBlob(call: io.ktor.server.application.ApplicationCall) {
    val pdsBlobService =
        blobService ?: return call.respond(
            HttpStatusCode.NotImplemented,
            PdsErrorResponse("Unsupported", "Blob service is not configured"),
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
        ) ?: return
    val contentType = call.resolveBlobContentType()
    if (!call.allowOAuthBlobUpload(principal, contentType)) return
    val repoDid = call.requireRepoDid(principal) ?: return
    if (!call.validateDeclaredBlobLength(maxBlobBytes)) return
    val body =
        call.readBoundedBlobBytes(maxBlobBytes) ?: run {
            call.respondBlobTooLarge(maxBlobBytes)
            return
        }
    val reservedBytes = call.reserveExternalContent(principal, externalContentQuota, body.size.toLong()) ?: return
    val result =
        withAccountWriteOrigin(principal.account.id, principal.account.identityEpoch) {
            pdsBlobService.uploadBlob(
                UploadBlobRequest(repo = repoDid, contentType = contentType, bytes = body),
            )
        }
    val uploaded = result.getOrNull()
    if (uploaded != null) {
        call.respond(HttpStatusCode.OK, uploaded)
        return
    }
    releaseExternalContent(principal, externalContentQuota, reservedBytes)
    call.respondForBlobError(result.exceptionOrNull())
}

private fun io.ktor.server.application.ApplicationCall.resolveBlobContentType(): String =
    request
        .header(HttpHeaders.ContentType)
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?: request
            .contentType()
            .toString()
            .takeIf(String::isNotBlank)
        ?: ContentType.Application.OctetStream
            .toString()

private suspend fun io.ktor.server.application.ApplicationCall.requireRepoDid(principal: XrpcPrincipal): AtprotoDid? =
    principal.account.did
        ?.let(AtprotoDid::parse)
        ?.getOrNull()
        ?: run {
            respond(
                HttpStatusCode.BadRequest,
                PdsErrorResponse("InvalidRequest", "Authenticated account does not have a valid DID"),
            )
            null
        }

private suspend fun io.ktor.server.application.ApplicationCall.validateDeclaredBlobLength(maxBlobBytes: Long): Boolean {
    val declaredLengthHeader = request.header(HttpHeaders.ContentLength) ?: return true
    val declaredLength = declaredLengthHeader.trim().toLongOrNull()
    if (declaredLength == null || declaredLength < 0L) {
        respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid Content-Length"))
        return false
    }
    if (declaredLength > maxBlobBytes) {
        respondBlobTooLarge(maxBlobBytes)
        return false
    }
    return true
}

private suspend fun ApplicationCall.readBoundedBlobBytes(limit: Long): ByteArray? {
    val channel = receiveChannel()
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(UPLOAD_CHUNK_BYTES)
    var total = 0L
    while (true) {
        val count = channel.readAvailable(buffer, 0, buffer.size)
        if (count < 0) break
        total += count
        if (total > limit) return null
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private suspend fun ApplicationCall.respondBlobTooLarge(maxBlobBytes: Long) {
    respond(HttpStatusCode.PayloadTooLarge, PdsErrorResponse("BlobTooLarge", "Blobs can be at most $maxBlobBytes bytes"))
}

private fun Route.registerXrpcGetBlob(context: XrpcRouteContext) {
    with(context) {
        get("/com.atproto.sync.getBlob", XrpcRepoDocs.getBlob) {
            val pdsBlobService =
                blobService ?: return@get call.respond(
                    HttpStatusCode.NotImplemented,
                    PdsErrorResponse("Unsupported", "Blob service is not configured"),
                )
            val didValue =
                call.request.queryParameters["did"]
                    ?.trim()
                    .orEmpty()
            val cidValue =
                call.request.queryParameters["cid"]
                    ?.trim()
                    .orEmpty()
            val did = AtprotoDid.parse(didValue).getOrNull()
            val cid = Cid.parse(cidValue).getOrNull()
            if (did == null || cid == null) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse("InvalidRequest", "did and cid are required"),
                )
                return@get
            }

            if (publicReads?.tryGetBlob(call, did, cid) == true) return@get
            val principal = call.requireRepoOwner(didValue) { respondBlobNotFound() } ?: return@get
            if (principal.oauth != null) return@get call.respondClosedToOAuthApps()
            val result =
                pdsBlobService.getBlob(
                    GetBlobRequest(
                        did = did,
                        cid = cid,
                    ),
                )
            val blob = result.getOrNull()
            if (blob != null) {
                val contentType =
                    runCatching {
                        ContentType.parse(blob.contentType)
                    }.getOrDefault(ContentType.Application.OctetStream)
                call.respondBytes(
                    bytes = blob.bytes,
                    contentType = contentType,
                    status = HttpStatusCode.OK,
                )
                return@get
            }
            if (result.isSuccess) {
                call.respondBlobNotFound()
                return@get
            }

            call.respondForBlobError(result.exceptionOrNull())
        }
    }
}
