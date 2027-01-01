@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.atproto.AtprotoMigrationStateStore
import app.logdate.server.atproto.AtprotoSessionTokenService
import app.logdate.server.atproto.InMemoryAtprotoMigrationStateStore
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.TokenService
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.HostedPlcOperationRepository
import app.logdate.server.identity.PlcOperationTokenService
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.didKeyFor
import app.logdate.server.oauth.OAuthAccessTokenService
import app.logdate.server.oauth.OAuthDpopVerifier
import app.logdate.server.oauth.OAuthNonceService
import app.logdate.server.passkeys.PasskeyStepUp
import app.logdate.server.passkeys.PasskeyStepUpProof
import app.logdate.server.routes.docs.XrpcMigrationDocs
import app.logdate.server.routes.docs.XrpcMigrationIdentityDocs
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcKeySupport
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.EmptyPdsResponse
import studio.hypertext.atproto.pds.GetBlobRequest
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.PdsErrorResponse
import studio.hypertext.atproto.plc.PlcDirectoryClient
import studio.hypertext.atproto.plc.PlcEncoding
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcOperations
import studio.hypertext.atproto.plc.PlcService
import studio.hypertext.atproto.plc.PlcUnsignedOperation
import studio.hypertext.atproto.syntax.Handle
import java.util.Base64
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi

/**
 * Standard ATProto inbound/outbound PDS migration XRPC endpoints.
 *
 * Mounted on `/xrpc` alongside existing PDS routes without modifying `XrpcRoutes.kt`.
 * Sensitive PLC signing operations require either a verified fresh passkey step-up assertion
 * or a single-use confirmation token issued via `requestPlcOperationSignature`.
 */
internal fun Route.xrpcMigrationRoutes(
    identityService: AtprotoIdentityService,
    accountRepository: AccountRepository,
    tokenService: TokenService? = null,
    atprotoSessionTokenService: AtprotoSessionTokenService? = null,
    oauthAccessTokenService: OAuthAccessTokenService? = null,
    oauthDpopVerifier: OAuthDpopVerifier? = null,
    oauthNonceService: OAuthNonceService? = null,
    publicOrigin: String? = null,
    repoImportService: RepoImportService? = null,
    blobService: PdsBlobService? = null,
    signingKeyService: SigningKeyService? = null,
    hostedPlcOperationRepository: HostedPlcOperationRepository? = null,
    plcDirectoryClient: PlcDirectoryClient? = null,
    migrationStateStore: AtprotoMigrationStateStore = InMemoryAtprotoMigrationStateStore(),
    plcOperationTokens: PlcOperationTokenService = PlcOperationTokenService(),
    passkeyStepUp: PasskeyStepUp? = null,
    blobExists: (suspend (AtprotoDid, String) -> Boolean)? = null,
) {
    val deps =
        MigrationRouteDeps(
            identityService = identityService,
            accountRepository = accountRepository,
            tokenService = tokenService,
            atprotoSessionTokenService = atprotoSessionTokenService,
            oauthAccessTokenService = oauthAccessTokenService,
            oauthDpopVerifier = oauthDpopVerifier,
            oauthNonceService = oauthNonceService,
            publicOrigin = publicOrigin,
            repoImportService = repoImportService,
            blobService = blobService,
            signingKeyService = signingKeyService,
            hostedPlcOperationRepository = hostedPlcOperationRepository,
            plcDirectoryClient = plcDirectoryClient,
            migrationStateStore = migrationStateStore,
            plcOperationTokens = plcOperationTokens,
            passkeyStepUp = passkeyStepUp,
            blobExists = blobExists,
            json =
                Json {
                    encodeDefaults = true
                    explicitNulls = true
                    ignoreUnknownKeys = true
                },
        )
    registerImportRepoRoute(deps)
    registerListMissingBlobsRoute(deps)
    registerAccountActivationRoutes(deps)
    registerAccountStatusRoutes(deps)
    registerIdentityCredentialRoutes(deps)
    registerSignPlcOperationRoute(deps)
    registerSubmitPlcOperationRoute(deps)
}

private class MigrationRouteDeps(
    val identityService: AtprotoIdentityService,
    val accountRepository: AccountRepository,
    val tokenService: TokenService?,
    val atprotoSessionTokenService: AtprotoSessionTokenService?,
    val oauthAccessTokenService: OAuthAccessTokenService?,
    val oauthDpopVerifier: OAuthDpopVerifier?,
    val oauthNonceService: OAuthNonceService?,
    val publicOrigin: String?,
    val repoImportService: RepoImportService?,
    val blobService: PdsBlobService?,
    val signingKeyService: SigningKeyService?,
    val hostedPlcOperationRepository: HostedPlcOperationRepository?,
    val plcDirectoryClient: PlcDirectoryClient?,
    val migrationStateStore: AtprotoMigrationStateStore,
    val plcOperationTokens: PlcOperationTokenService,
    val passkeyStepUp: PasskeyStepUp?,
    val blobExists: (suspend (AtprotoDid, String) -> Boolean)?,
    val json: Json,
) {
    suspend fun requireOwner(call: ApplicationCall): Account? {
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
            ) ?: return null
        if (principal.oauth != null) {
            call.respondClosedToOAuthApps()
            return null
        }
        return principal.account
    }

    suspend fun hasBlob(
        did: AtprotoDid,
        cidString: String,
    ): Boolean {
        if (blobExists != null) return blobExists.invoke(did, cidString)
        val cid =
            studio.hypertext.atproto.repo.Cid
                .parse(cidString)
                .getOrNull()
                ?: return false
        val service = blobService ?: return false
        return service.getBlob(GetBlobRequest(did = did, cid = cid)).getOrNull() != null
    }

    suspend fun latestPlcHead(did: AtprotoDid): Pair<String, PlcOperation>? {
        plcDirectoryClient?.getAuditLog(did)?.getOrNull()?.lastOrNull { !it.nullified }?.let { entry ->
            val operation = entry.operation as? PlcOperation
            if (operation != null) return entry.cid to operation
        }
        val stored = hostedPlcOperationRepository?.listByDid(did.toString()).orEmpty()
        if (stored.isEmpty()) return null
        val links =
            stored.mapNotNull { row ->
                runCatching { json.decodeFromString(PlcOperation.serializer(), row.operationJson) }
                    .getOrNull()
                    ?.let { op -> (row.cid ?: PlcEncoding.operationCid(op)) to op }
            }
        val parentCids = links.mapNotNull { it.second.prev }.toSet()
        return links.singleOrNull { it.first !in parentCids }
    }
}

private fun Route.registerImportRepoRoute(deps: MigrationRouteDeps) {
    post("/com.atproto.repo.importRepo", XrpcMigrationDocs.importRepo) {
        val account = deps.requireOwner(call) ?: return@post
        val service =
            deps.repoImportService ?: return@post call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("Unsupported", "Repo import service is not configured"),
            )
        val did =
            account.did?.let(AtprotoDid::parse)?.getOrNull()
                ?: return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Account has no valid DID"))
        val contentType =
            call.request.headers[HttpHeaders.ContentType]
                ?.substringBefore(';')
                ?.trim()
        if (!contentType.isNullOrEmpty() &&
            !contentType.equals("application/vnd.ipld.car", ignoreCase = true) &&
            !contentType.equals(ContentType.Application.OctetStream.toString(), ignoreCase = true)
        ) {
            return@post call.respond(
                HttpStatusCode.BadRequest,
                PdsErrorResponse("InvalidRequest", "Content-Type must be application/vnd.ipld.car"),
            )
        }
        val result = service.importCar(did, call.receive<ByteArray>())
        if (result.isFailure) {
            val message = result.exceptionOrNull()?.message ?: "Invalid CAR repository"
            Napier.w("Repo import rejected for $did: $message")
            return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", message))
        }
        call.respond(HttpStatusCode.OK, EmptyPdsResponse())
    }
}

private fun Route.registerListMissingBlobsRoute(deps: MigrationRouteDeps) {
    get("/com.atproto.repo.listMissingBlobs", XrpcMigrationDocs.listMissingBlobs) {
        val account = deps.requireOwner(call) ?: return@get
        val did =
            account.did?.let(AtprotoDid::parse)?.getOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Account has no valid DID"))
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 500).coerceIn(1, 1000)
        val cursor =
            call.request.queryParameters["cursor"]
                ?.trim()
                ?.takeIf(String::isNotEmpty)
        val referenced = deps.repoImportService?.referencedBlobs(did).orEmpty()
        val missing =
            referenced
                .filter { ref -> !deps.hasBlob(did, ref.cid.toString()) }
                .sortedBy { it.cid.toString() }
                .filter { ref -> cursor == null || ref.cid.toString() > cursor }
        val page = missing.take(limit)
        val nextCursor =
            page
                .lastOrNull()
                ?.cid
                ?.toString()
                ?.takeIf { missing.size > page.size }
        call.respond(
            HttpStatusCode.OK,
            ListMissingBlobsResponse(
                cursor = nextCursor,
                blobs = page.map { MissingBlobRecord(cid = it.cid.toString(), recordUri = it.recordUri) },
            ),
        )
    }
}

private fun Route.registerAccountActivationRoutes(deps: MigrationRouteDeps) {
    post("/com.atproto.server.activateAccount", XrpcMigrationDocs.activateAccount) {
        val account = deps.requireOwner(call) ?: return@post
        deps.migrationStateStore.activate(account.id)
        call.respond(HttpStatusCode.OK, EmptyPdsResponse())
    }

    post("/com.atproto.server.deactivateAccount", XrpcMigrationDocs.deactivateAccount) {
        val account = deps.requireOwner(call) ?: return@post
        val body = runCatching { call.receive<DeactivateAccountRequest>() }.getOrElse { DeactivateAccountRequest() }
        val deleteAfter =
            body.deleteAfter?.trim()?.takeIf(String::isNotEmpty)?.let { raw ->
                runCatching { Instant.parse(raw) }.getOrNull()
                    ?: return@post call.respond(
                        HttpStatusCode.BadRequest,
                        PdsErrorResponse("InvalidRequest", "deleteAfter must be a valid ISO-8601 timestamp"),
                    )
            }
        deps.migrationStateStore.deactivate(account.id, deleteAfter = deleteAfter)
        call.respond(HttpStatusCode.OK, EmptyPdsResponse())
    }
}

private fun Route.registerAccountStatusRoutes(deps: MigrationRouteDeps) {
    get("/com.atproto.server.checkAccountStatus", XrpcMigrationDocs.checkAccountStatus) {
        val account = deps.requireOwner(call) ?: return@get
        val state = deps.migrationStateStore.get(account.id)
        val did = account.did?.let(AtprotoDid::parse)?.getOrNull()
        val counts = did?.let { deps.repoImportService?.statusCounts(it) } ?: RepoImportService.RepoStatusCounts()
        val referenced = did?.let { deps.repoImportService?.referencedBlobs(it) }.orEmpty()
        val importedBlobCount = if (did != null) referenced.count { deps.hasBlob(did, it.cid.toString()) } else 0
        call.respond(
            HttpStatusCode.OK,
            CheckAccountStatusResponse(
                activated = state.activated,
                validDid = did != null,
                repoCommit = counts.repoCommit.orEmpty(),
                repoRev = counts.repoRev.orEmpty(),
                repoBlocks = counts.repoBlocks,
                indexedRecords = counts.indexedRecords,
                privateStateValues = 0,
                expectedBlobs = referenced.size,
                importedBlobs = importedBlobCount,
            ),
        )
    }

    post("/com.atproto.server.reserveSigningKey", XrpcMigrationDocs.reserveSigningKey) {
        val account = deps.requireOwner(call) ?: return@post
        val keys =
            deps.signingKeyService ?: return@post call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("Unsupported", "Signing key service is not configured"),
            )
        val body = runCatching { call.receive<ReserveSigningKeyRequest>() }.getOrElse { ReserveSigningKeyRequest() }
        val requestedDid = body.did?.trim()?.takeIf(String::isNotEmpty)
        if (requestedDid != null && account.did != null && requestedDid != account.did) {
            return@post call.respond(
                HttpStatusCode.Conflict,
                PdsErrorResponse("InvalidRequest", "Requested DID does not match authenticated account"),
            )
        }
        val activeKey = keys.ensureActiveKey(account.id)
        call.respond(HttpStatusCode.OK, ReserveSigningKeyResponse(signingKey = didKeyFor(activeKey.publicKeyMultibase)))
    }
}

private fun Route.registerIdentityCredentialRoutes(deps: MigrationRouteDeps) {
    get("/com.atproto.identity.getRecommendedDidCredentials", XrpcMigrationIdentityDocs.getRecommendedDidCredentials) {
        val account = deps.requireOwner(call) ?: return@get
        val signingKeyDid =
            deps.signingKeyService
                ?.ensureActiveKey(account.id)
                ?.let { didKeyFor(it.publicKeyMultibase) }
                ?: account.signingKeyPublic?.let { "did:key:$it" }
        val rotationKeys = listOfNotNull(account.plcRecoveryDidKey, signingKeyDid).distinct()
        val alsoKnownAs = account.handle?.let { listOf("at://$it") }.orEmpty()
        val verificationMethods = signingKeyDid?.let { mapOf("atproto" to it) }.orEmpty()
        val services =
            mapOf(
                "atproto_pds" to PlcService(type = "AtprotoPersonalDataServer", endpoint = deps.identityService.config.pdsServiceEndpoint),
            )
        call.respond(
            HttpStatusCode.OK,
            RecommendedDidCredentialsResponse(rotationKeys, alsoKnownAs, verificationMethods, services),
        )
    }

    post("/com.atproto.identity.requestPlcOperationSignature", XrpcMigrationIdentityDocs.requestPlcOperationSignature) {
        val account = deps.requireOwner(call) ?: return@post
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val did =
            account.did?.takeIf { it.startsWith("did:plc:") }
                ?: return@post call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse("InvalidRequest", "Account does not have a did:plc identity"),
                )
        deps.plcOperationTokens.requestToken(account, did)
        call.respond(HttpStatusCode.OK, EmptyPdsResponse())
    }
}

private fun Route.registerSignPlcOperationRoute(deps: MigrationRouteDeps) {
    post("/com.atproto.identity.signPlcOperation", XrpcMigrationIdentityDocs.signPlcOperation) {
        val account = deps.requireOwner(call) ?: return@post
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val keys =
            deps.signingKeyService ?: return@post call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("Unsupported", "Signing key service is not configured"),
            )
        val did =
            call.requirePlcDid(account) ?: return@post
        val request =
            runCatching { call.receive<SignPlcOperationRequest>() }.getOrElse {
                return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid request body"))
            }
        val authorized =
            verifyPlcConfirmation(
                account = account,
                did = did.toString(),
                token = request.token,
                passkeyChallenge = request.passkeyChallenge,
                passkeyCredential = request.passkeyCredential,
                plcOperationTokens = deps.plcOperationTokens,
                passkeyStepUp = deps.passkeyStepUp,
            )
        if (!authorized) {
            return@post call.respond(
                HttpStatusCode.Forbidden,
                PdsErrorResponse("InvalidToken", "A valid confirmation token or fresh passkey assertion is required"),
            )
        }
        val signedOperation = signPlcOperation(call, account, did, request, keys, deps) ?: return@post
        call.respond(HttpStatusCode.OK, SignPlcOperationResponse(operation = signedOperation))
    }
}

private suspend fun signPlcOperation(
    call: ApplicationCall,
    account: Account,
    did: AtprotoDid,
    request: SignPlcOperationRequest,
    keys: SigningKeyService,
    deps: MigrationRouteDeps,
): PlcOperation? {
    val activeKey =
        keys.findActiveKey(account.id)
            ?: return call.respondError(HttpStatusCode.Conflict, "InvalidRequest", "No active signing key is available for this account")
    val activeDidKey = didKeyFor(activeKey.publicKeyMultibase)
    val head =
        deps.latestPlcHead(did)
            ?: return call.respondError(HttpStatusCode.Conflict, "InvalidRequest", "No existing PLC operation found for $did")
    if (activeDidKey !in head.second.rotationKeys) {
        return call.respondError(
            HttpStatusCode.Conflict,
            "InvalidRequest",
            "Server signing key is not authorized as a rotation key on $did",
        )
    }
    val rotationKeys = request.rotationKeys ?: head.second.rotationKeys
    val alsoKnownAs = request.alsoKnownAs ?: head.second.alsoKnownAs
    val verificationMethods = request.verificationMethods ?: head.second.verificationMethods
    val services = request.services ?: head.second.services
    validatePlcFields(rotationKeys, alsoKnownAs, verificationMethods, services)?.let {
        return call.respondError(HttpStatusCode.BadRequest, "InvalidRequest", it)
    }
    val unsigned =
        PlcUnsignedOperation(
            prev = head.first,
            services = services,
            alsoKnownAs = alsoKnownAs,
            rotationKeys = rotationKeys,
            verificationMethods = verificationMethods,
        )
    val curve =
        EcCurve.fromSigningKeyAlgorithm(activeKey.algorithm)
            ?: return call.respondError(HttpStatusCode.InternalServerError, "InternalServerError", "Unsupported signing key algorithm")
    val signature = EcKeySupport.signSha256(keys.decryptPrivateKey(activeKey), curve, PlcEncoding.encodeUnsigned(unsigned))
    return unsigned.signed(Base64.getUrlEncoder().withoutPadding().encodeToString(signature))
}

private fun Route.registerSubmitPlcOperationRoute(deps: MigrationRouteDeps) {
    post("/com.atproto.identity.submitPlcOperation", XrpcMigrationIdentityDocs.submitPlcOperation) {
        val account = deps.requireOwner(call) ?: return@post
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        val directory =
            deps.plcDirectoryClient ?: return@post call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("Unsupported", "PLC directory submission is not configured"),
            )
        val did = call.requirePlcDid(account) ?: return@post
        val request =
            runCatching { call.receive<SubmitPlcOperationRequest>() }.getOrElse {
                return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", "Invalid request body"))
            }
        val operation = request.operation
        if (operation.type != PlcOperation.TYPE || operation.sig.isNullOrBlank()) {
            return@post call.respond(
                HttpStatusCode.BadRequest,
                PdsErrorResponse("InvalidRequest", "Operation must be a signed plc_operation"),
            )
        }
        validatePlcFields(operation.rotationKeys, operation.alsoKnownAs, operation.verificationMethods, operation.services)?.let {
            return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", it))
        }
        val authorizedKeys = authorizedPlcKeys(call, did, operation, deps.latestPlcHead(did)) ?: return@post
        if (!verifyOperationSignature(operation, authorizedKeys)) {
            return@post call.respond(
                HttpStatusCode.Forbidden,
                PdsErrorResponse("InvalidSignature", "Operation signature is not valid for the authorized rotation keys"),
            )
        }
        val submitted = directory.submit(did, operation)
        if (submitted.isFailure) {
            val message = submitted.exceptionOrNull()?.message ?: "PLC directory rejected operation"
            Napier.w("PLC submit rejected for $did: $message")
            return@post call.respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRequest", message))
        }
        call.respond(HttpStatusCode.OK, EmptyPdsResponse())
    }
}

private suspend fun ApplicationCall.requirePlcDid(account: Account): AtprotoDid? =
    account.did
        ?.let(AtprotoDid::parse)
        ?.getOrNull()
        ?.takeIf { it.method == "plc" }
        ?: respondError(HttpStatusCode.BadRequest, "InvalidRequest", "Account does not have a did:plc identity")

private suspend fun ApplicationCall.respondError(
    status: HttpStatusCode,
    error: String,
    message: String,
): Nothing? {
    respond(status, PdsErrorResponse(error, message))
    return null
}

private suspend fun authorizedPlcKeys(
    call: ApplicationCall,
    did: AtprotoDid,
    operation: PlcOperation,
    head: Pair<String, PlcOperation>?,
): List<String>? =
    if (head == null) {
        if (!operation.isGenesis || PlcEncoding.deriveDid(operation) != did) {
            call.respondError(HttpStatusCode.BadRequest, "InvalidRequest", "Genesis operation must derive $did")
        } else {
            operation.rotationKeys
        }
    } else if (operation.prev != head.first) {
        call.respondError(HttpStatusCode.Conflict, "InvalidRequest", "Operation prev CID does not match the current PLC head")
    } else {
        head.second.rotationKeys
    }

private suspend fun verifyPlcConfirmation(
    account: Account,
    did: String,
    token: String?,
    passkeyChallenge: String?,
    passkeyCredential: PasskeyAuthenticationResponse?,
    plcOperationTokens: PlcOperationTokenService,
    passkeyStepUp: PasskeyStepUp?,
): Boolean {
    if (!token.isNullOrBlank()) {
        return plcOperationTokens.consume(account.id, did, token)
    }
    if (!passkeyChallenge.isNullOrBlank() && passkeyCredential != null && passkeyStepUp != null) {
        return passkeyStepUp.verify(account.id, PasskeyStepUpProof(passkeyChallenge, passkeyCredential))
    }
    return false
}

private fun validatePlcFields(
    rotationKeys: List<String>,
    alsoKnownAs: List<String>,
    verificationMethods: Map<String, String>,
    services: Map<String, PlcService>,
): String? {
    if (rotationKeys.isEmpty() || rotationKeys.size > 5) {
        return "rotationKeys must contain between 1 and 5 entries"
    }
    if (!rotationKeys.all(::isValidDidKey)) {
        return "Every rotationKey must be a valid did:key"
    }
    if (alsoKnownAs.any { !it.startsWith("at://") || Handle.parse(it.removePrefix("at://")).isFailure }) {
        return "Every alsoKnownAs entry must be a canonical at:// handle URI"
    }
    if (!verificationMethods.values.all(::isValidDidKey)) {
        return "Every verificationMethod must be a valid did:key"
    }
    val pds = services["atproto_pds"]
    if (pds != null && (!pds.endpoint.startsWith("https://") || pds.type != "AtprotoPersonalDataServer")) {
        return "atproto_pds service must use type AtprotoPersonalDataServer and an https:// endpoint"
    }
    return null
}

private fun isValidDidKey(value: String): Boolean =
    value.startsWith("did:key:") && runCatching { EcKeySupport.decodePublicKey(value.removePrefix("did:key:")) }.isSuccess

private fun verifyOperationSignature(
    operation: PlcOperation,
    authorizedKeys: List<String>,
): Boolean {
    val sig = operation.sig ?: return false
    val signatureBytes = runCatching { decodeBase64Url(sig) }.getOrNull() ?: return false
    val payload = PlcEncoding.encodeUnsigned(operation.unsigned())
    return authorizedKeys.any { didKey ->
        if (!didKey.startsWith("did:key:")) return@any false
        runCatching {
            val decoded = EcKeySupport.decodePublicKey(didKey.removePrefix("did:key:"))
            EcKeySupport.hasLowS(signatureBytes, decoded.curve) &&
                EcKeySupport.verifySha256(decoded.publicKey, decoded.curve, payload, signatureBytes)
        }.getOrDefault(false)
    }
}

private fun decodeBase64Url(value: String): ByteArray {
    val padded =
        when (value.length % 4) {
            0 -> value
            2 -> "$value=="
            3 -> "$value="
            else -> throw IllegalArgumentException("Invalid base64url length")
        }
    return Base64.getUrlDecoder().decode(padded)
}

@Serializable
internal data class MissingBlobRecord(
    val cid: String,
    val recordUri: String,
)

@Serializable
internal data class ListMissingBlobsResponse(
    val cursor: String? = null,
    val blobs: List<MissingBlobRecord>,
)

@Serializable
internal data class DeactivateAccountRequest(
    val deleteAfter: String? = null,
)

@Serializable
internal data class CheckAccountStatusResponse(
    val activated: Boolean,
    val validDid: Boolean,
    val repoCommit: String,
    val repoRev: String,
    val repoBlocks: Int,
    val indexedRecords: Int,
    val privateStateValues: Int,
    val expectedBlobs: Int,
    val importedBlobs: Int,
)

@Serializable
internal data class ReserveSigningKeyRequest(
    val did: String? = null,
)

@Serializable
internal data class ReserveSigningKeyResponse(
    val signingKey: String,
)

@Serializable
internal data class RecommendedDidCredentialsResponse(
    val rotationKeys: List<String>,
    val alsoKnownAs: List<String>,
    val verificationMethods: Map<String, String>,
    val services: Map<String, PlcService>,
)

@Serializable
internal data class SignPlcOperationRequest(
    val token: String? = null,
    val passkeyChallenge: String? = null,
    val passkeyCredential: PasskeyAuthenticationResponse? = null,
    val rotationKeys: List<String>? = null,
    val alsoKnownAs: List<String>? = null,
    val verificationMethods: Map<String, String>? = null,
    val services: Map<String, PlcService>? = null,
)

@Serializable
internal data class SignPlcOperationResponse(
    val operation: PlcOperation,
)

@Serializable
internal data class SubmitPlcOperationRequest(
    val operation: PlcOperation,
)
