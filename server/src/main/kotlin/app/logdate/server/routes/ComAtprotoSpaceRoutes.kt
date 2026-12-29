package app.logdate.server.routes

import app.logdate.lexicon.app.logdate.crypto.Sealed
import app.logdate.lexicon.app.logdate.space.UploadBlobOutput
import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.database.toJavaUUID
import app.logdate.server.entitlements.EntitlementEnforcer
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.adoption.IdentityWriteRefusedException
import app.logdate.server.logdate.LogDateBlobNamespace
import app.logdate.server.logdate.LogDateBlobStorage
import app.logdate.server.logdate.LogDateBlobStreamRequest
import app.logdate.server.logdate.ObjectUpload
import app.logdate.server.logdate.SpaceObjectUploads
import app.logdate.server.migration.SpaceMigrationHolds
import app.logdate.server.migration.SpaceWriteRefusal
import app.logdate.server.oauth.OAuthAccessTokenService
import app.logdate.server.oauth.OAuthDpopVerifier
import app.logdate.server.oauth.OAuthNonceService
import app.logdate.server.oauth.OAuthScopes
import app.logdate.server.oauth.OAuthUseDpopNonceException
import app.logdate.server.ratelimit.FixedWindowRateLimiter
import app.logdate.server.routes.docs.XrpcComAtprotoSpaceDocs
import app.logdate.server.space.MAX_SPACE_CHANGES_LIMIT
import app.logdate.server.space.SpaceBlob
import app.logdate.server.space.SpaceBlobPurgingException
import app.logdate.server.space.SpaceCursorTooOldException
import app.logdate.server.space.SpaceInvalidRecordException
import app.logdate.server.space.SpaceMissingBlobException
import app.logdate.server.space.SpaceQuota
import app.logdate.server.space.SpaceQuotaExceededException
import app.logdate.server.space.SpaceRecordWrite
import app.logdate.server.space.SpaceStore
import app.logdate.server.space.SpaceSwapException
import app.logdate.server.space.SpaceUploadReservation
import app.logdate.server.space.checkSealedRecord
import app.logdate.server.transfer.TransferSlots
import app.logdate.space.SpaceRef
import app.logdate.space.SpaceTypes
import io.github.aakira.napier.Napier
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import studio.hypertext.atproto.lexicon.data.Blob
import studio.hypertext.atproto.lexicon.data.CidLink
import studio.hypertext.atproto.pds.PdsErrorResponse
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.syntax.RecordKey
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val SPACE_RECORD_NOT_FOUND = "RecordNotFound"
private const val SPACE_CURSOR_TOO_OLD = "CursorTooOld"
private const val SPACE_ACCOUNT_STORAGE_CHANGED = "AccountStorageChanged"
private const val SPACE_HOLD_RETRY_AFTER_SECONDS = 60
private const val DEFAULT_LIST_LIMIT = 200
private const val MAX_APPLY_WRITES = 200
private const val MAX_WRITTEN_BLOBS = 64
private const val SPACE_BLOB_MIME = "application/octet-stream"
private const val AUTH_FULL_INCLUDE_SCOPE = "include:app.logdate.authFull"
private const val SPACE_SCOPE = "space"
private const val SPACE_SCOPE_PREFIX = "space:"
private const val WRITE_CREATE = "com.atproto.space.applyWrites#create"
private const val WRITE_UPDATE = "com.atproto.space.applyWrites#update"
private const val WRITE_DELETE = "com.atproto.space.applyWrites#delete"
private const val RESULT_CREATE = "com.atproto.space.applyWrites#createResult"
private const val RESULT_UPDATE = "com.atproto.space.applyWrites#updateResult"
private const val RESULT_DELETE = "com.atproto.space.applyWrites#deleteResult"
private const val DPOP_HEADER = "DPoP"
private const val DPOP_NONCE_HEADER = "DPoP-Nonce"
private const val DEFAULT_HTTPS_PORT = 443
private const val DEFAULT_HTTP_PORT = 80
private val SYNC_AUTH_TTL = 15.minutes

private val comSpaceJson = Json { ignoreUnknownKeys = true }

/** Optional OAuth DPoP verification collaborators for `com.atproto.space.*` routes. */
data class ComAtprotoSpaceOAuth(
    val accountRepository: AccountRepository,
    val identityService: AtprotoIdentityService,
    val accessTokenService: OAuthAccessTokenService,
    val dpopVerifier: OAuthDpopVerifier,
    val nonceService: OAuthNonceService,
    val publicOrigin: String? = null,
)

@Serializable
internal data class CreateSpaceInput(
    val type: String? = null,
    val skey: String? = null,
    val space: String? = null,
)

@Serializable
internal data class SpaceDescriptorOutput(
    val space: String,
    val uri: String,
    val authority: String,
    val type: String,
    val skey: String,
    val seq: Long,
)

@Serializable
internal data class SpaceCreateRecordInput(
    val space: String,
    val collection: String = Sealed.TYPE,
    val rkey: String,
    val record: JsonObject,
    val blobs: List<String>? = null,
    val validate: Boolean? = null,
)

@Serializable
internal data class SpaceCreateRecordOutput(
    val uri: String,
    val cid: String,
    val seq: Long,
)

@Serializable
internal data class SpaceApplyWriteItem(
    @SerialName("\$type")
    val type: String,
    val collection: String = Sealed.TYPE,
    val rkey: String,
    val value: JsonObject? = null,
    val blobs: List<String>? = null,
    val swapRecord: String? = null,
)

@Serializable
internal data class SpaceApplyWritesInput(
    val space: String,
    val writes: List<SpaceApplyWriteItem>,
    val validate: Boolean? = null,
)

@Serializable
internal data class SpaceApplyWriteResultOutput(
    @SerialName("\$type")
    val type: String,
    val uri: String? = null,
    val cid: String? = null,
    val seq: Long,
)

@Serializable
internal data class SpaceApplyWritesOutput(
    val results: List<SpaceApplyWriteResultOutput>,
    val seq: Long,
)

@Serializable
internal data class SpaceClearRecordsInput(
    val space: String,
    val collection: String? = null,
)

@Serializable
internal data class SpaceClearRecordsOutput(
    val deletedCount: Int,
    val seq: Long,
)

@Serializable
internal data class AuthorizeSpaceSyncInput(
    val space: String,
    val audience: String? = null,
    val scope: String? = null,
)

@Serializable
internal data class AuthorizeSpaceSyncOutput(
    val space: String,
    val authority: String,
    val authorized: Boolean,
    val authorizationId: String,
    val cursor: Long,
    val expiresAt: String,
    val maxChangesLimit: Int,
)

@Serializable
internal data class ConfirmRegistrationInput(
    val space: String,
    val registrationId: String? = null,
    val handle: String? = null,
)

@Serializable
internal data class ConfirmRegistrationOutput(
    val space: String,
    val authority: String,
    val registered: Boolean,
    val confirmedAt: String,
    val cursor: Long,
)

@Serializable
internal data class SpaceGetRecordOutput(
    val uri: String,
    val cid: String,
    val seq: Long,
    val value: Sealed,
)

@Serializable
internal data class SpaceListOpOutput(
    val rkey: String,
    val seq: Long,
    val deleted: Boolean,
    val cid: String? = null,
    val value: Sealed? = null,
)

@Serializable
internal data class SpaceListRecordsOutput(
    val ops: List<SpaceListOpOutput>,
    val cursor: Long,
    val hasMore: Boolean,
)

/**
 * Standard ATProto Spaces Public Beta (`com.atproto.space.*`) XRPC routes backed by [SpaceStore].
 *
 * Accepts both LogDate `Authorization: Bearer` tokens (via [auth]) and DPoP OAuth tokens (via
 * [oauth]) carrying `include:app.logdate.authFull` or `space` permissions. Legacy
 * `app.logdate.space.*` routes remain intact in [spaceXrpcRoutes].
 */
fun Route.comAtprotoSpaceRoutes(
    enabled: Boolean,
    store: SpaceStore?,
    blobStorage: LogDateBlobStorage?,
    auth: LogDateAccountAuth,
    oauth: ComAtprotoSpaceOAuth? = null,
    entitlementEnforcer: EntitlementEnforcer? = null,
    rateLimiter: FixedWindowRateLimiter = FixedWindowRateLimiter(),
    rateLimits: SpaceRateLimits = SpaceRateLimits(),
    transfers: TransferSlots = TransferSlots(),
    maxBlobBytes: Long = MAX_SPACE_BLOB_BYTES,
    migrationHolds: SpaceMigrationHolds = SpaceMigrationHolds.None,
    objectUploads: SpaceObjectUploads = SpaceObjectUploads.Direct,
) {
    val records = store?.takeIf { enabled }
    val blobs = records?.let { recordStore -> blobStorage?.let { SpaceObjects(recordStore, it, transfers, objectUploads) } }
    val gate = ComSpaceGate(auth, oauth, rateLimiter, rateLimits, migrationHolds)
    route("/xrpc") {
        createSpaceRoute(records, gate)
        getSpaceRoute(records, gate)
        createRecordRoute(records, gate, entitlementEnforcer)
        applyWritesRoute(records, gate, entitlementEnforcer)
        clearRecordsRoute(records, gate)
        authorizeSpaceSyncRoute(records, gate)
        confirmRegistrationRoute(records, gate)
        getSpaceRecordRoute(records, gate)
        listSpaceRecordsRoute(records, gate)
        uploadSpaceBlobRoute(blobs, gate, entitlementEnforcer, maxBlobBytes)
        getSpaceBlobRoute(blobs, gate)
    }
}

private class ComSpaceGate(
    private val bearerAuth: LogDateAccountAuth,
    private val oauth: ComAtprotoSpaceOAuth?,
    private val limiter: FixedWindowRateLimiter,
    private val limits: SpaceRateLimits,
    private val holds: SpaceMigrationHolds,
) {
    suspend fun <T : Any> admit(
        call: ApplicationCall,
        service: T?,
        budget: SpaceBudget,
    ): Pair<Account, T>? {
        val admitted = authorize(call, service) ?: return null
        if (!spend(call, admitted.first, budget)) return null
        return admitted
    }

    suspend fun <T : Any> authorize(
        call: ApplicationCall,
        service: T?,
    ): Pair<Account, T>? {
        val account = requireAccount(call) ?: return null
        if (service == null) {
            call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("MethodNotImplemented", "Personal spaces aren't enabled on this server"),
            )
            return null
        }
        return account to service
    }

    private suspend fun requireAccount(call: ApplicationCall): Account? {
        val header = call.request.header(HttpHeaders.Authorization)
        if (header == null || !header.startsWith("DPoP ")) {
            return bearerAuth.requireLogDateAccount(call)
        }
        val oauthServices = oauth
        if (oauthServices == null) {
            call.respond(
                HttpStatusCode.NotImplemented,
                PdsErrorResponse("Unsupported", "OAuth DPoP auth is not configured"),
            )
            return null
        }
        return requireSpaceOAuthAccount(call, header.removePrefix("DPoP ").trim(), oauthServices)
    }

    @OptIn(ExperimentalUuidApi::class)
    suspend fun writable(
        call: ApplicationCall,
        account: Account,
    ): Boolean {
        when (holds.spaceWriteRefusal(account.id.toJavaUUID(), account.storageMode)) {
            null -> {
                return true
            }

            SpaceWriteRefusal.Held -> {
                call.response.header(HttpHeaders.RetryAfter, SPACE_HOLD_RETRY_AFTER_SECONDS.toString())
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    PdsErrorResponse(SERVER_BUSY, "This journal is being switched back; send this change again later"),
                )
            }

            SpaceWriteRefusal.StorageChanged -> {
                call.respond(
                    HttpStatusCode.Conflict,
                    PdsErrorResponse(SPACE_ACCOUNT_STORAGE_CHANGED, "This account's journal is no longer kept in its personal space"),
                )
            }
        }
        return false
    }

    @OptIn(ExperimentalUuidApi::class)
    suspend fun spend(
        call: ApplicationCall,
        account: Account,
        budget: SpaceBudget,
    ): Boolean = call.spendSpaceBudget(limiter, limits, budget, account.id.toString())
}

private suspend fun requireSpaceOAuthAccount(
    call: ApplicationCall,
    accessToken: String,
    services: ComAtprotoSpaceOAuth,
): Account? {
    val challenge = services.nonceService.challenge()
    call.response.headers.append(DPOP_NONCE_HEADER, challenge.current)
    val accessClaims =
        services.accessTokenService.validateAccessToken(accessToken)
            ?: return call.respondDpopAuthRequired("Invalid DPoP access token", "invalid_token")
    val proof =
        call.request
            .header(DPOP_HEADER)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: return call.respondDpopAuthRequired("Missing DPoP proof", "invalid_dpop_proof")
    val htu = services.publicOrigin?.let { it.trimEnd('/') + call.request.path() } ?: call.absoluteRequestUrl()
    val verification =
        try {
            services.dpopVerifier.verify(
                proof = proof,
                method = call.request.httpMethod.value,
                htu = htu,
                nonceChallenge = challenge,
                expectedAth = services.dpopVerifier.accessTokenHash(accessToken),
            )
        } catch (error: Exception) {
            Napier.e("Could not check a DPoP proof for com.atproto.space", error)
            call.respond(
                HttpStatusCode.ServiceUnavailable,
                PdsErrorResponse("TemporarilyUnavailable", "The server could not check this request. Try again shortly."),
            )
            return null
        }
    val verified =
        verification.getOrElse { error ->
            return call.respondDpopAuthRequired(
                error.message ?: "Invalid DPoP proof",
                if (error is OAuthUseDpopNonceException) "use_dpop_nonce" else "invalid_dpop_proof",
            )
        }
    if (verified.keyThumbprint != accessClaims.keyThumbprint) {
        return call.respondDpopAuthRequired("DPoP proof does not match the access token", "invalid_token")
    }
    val scopes = OAuthScopes.parse(accessClaims.scope)
    if (!hasSpacePermission(scopes)) {
        call.respond(
            HttpStatusCode.Forbidden,
            PdsErrorResponse(
                "InsufficientScope",
                "This OAuth grant does not include include:app.logdate.authFull or space permission",
            ),
        )
        return null
    }
    return services.accountRepository
        .findByDid(accessClaims.subjectDid)
        ?.takeIf(Account::isActive)
        ?.let { services.identityService.ensureIdentity(it) }
        ?: call.respondDpopAuthRequired("Account not found for DPoP access token", "invalid_token")
}

internal fun hasSpacePermission(scopes: Set<String>): Boolean =
    scopes.any { scope -> scope == AUTH_FULL_INCLUDE_SCOPE || scope == SPACE_SCOPE || scope.startsWith(SPACE_SCOPE_PREFIX) }

private fun Route.createSpaceRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    post("/com.atproto.space.createSpace", XrpcComAtprotoSpaceDocs.createSpace) {
        val (account, store) = gate.admit(call, records, SpaceBudget.RECORD_WRITES) ?: return@post
        if (!gate.writable(call, account)) return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_DELETE_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input = decodeComSpaceOrNull<CreateSpaceInput>(bytes) ?: return@post call.respondInvalid("Invalid createSpace input")
        val did = account.did ?: return@post call.respondMissing(SPACE_RECORD_NOT_FOUND)
        val personal = SpaceRef.personal(did)
        val requested =
            when {
                input.space != null -> {
                    call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
                }

                input.type != null -> {
                    val skey = input.skey ?: "self"
                    if (input.type != SpaceTypes.PERSONAL || skey != "self") {
                        return@post call.respondInvalid("Only the owner's personal self space is supported")
                    }
                    personal
                }

                else -> {
                    personal
                }
            }
        val seq = latestSeq(store, requested)
        call.respond(
            SpaceDescriptorOutput(
                space = requested.uri,
                uri = requested.uri,
                authority = requested.authority,
                type = requested.type,
                skey = requested.skey,
                seq = seq,
            ),
        )
    }
}

private fun Route.getSpaceRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    get("/com.atproto.space.getSpace", XrpcComAtprotoSpaceDocs.getSpace) {
        val (account, store) = gate.admit(call, records, SpaceBudget.READS) ?: return@get
        val space = call.ownSpace(call.request.queryParameters["space"], account, SPACE_RECORD_NOT_FOUND) ?: return@get
        val seq = latestSeq(store, space)
        call.respond(
            SpaceDescriptorOutput(
                space = space.uri,
                uri = space.uri,
                authority = space.authority,
                type = space.type,
                skey = space.skey,
                seq = seq,
            ),
        )
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun Route.createRecordRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
    quota: EntitlementEnforcer?,
) {
    post("/com.atproto.space.createRecord", XrpcComAtprotoSpaceDocs.createRecord) {
        val (account, store) = gate.admit(call, records, SpaceBudget.RECORD_WRITES) ?: return@post
        if (!gate.writable(call, account)) return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_RECORD_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input = decodeComSpaceOrNull<SpaceCreateRecordInput>(bytes) ?: return@post call.respondInvalid("Invalid createRecord input")
        val space = call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
        if (input.collection != Sealed.TYPE) return@post call.respondInvalid("Only ${Sealed.TYPE} records can be stored in a space")
        if (!isComRecordKey(input.rkey)) return@post call.respondInvalid("rkey must be a record key")
        val blobs = input.blobs.orEmpty()
        if (blobs.size > MAX_WRITTEN_BLOBS) return@post call.respondInvalid("A record can refer to at most $MAX_WRITTEN_BLOBS blobs")
        if (!blobs.all(::isCid)) return@post call.respondInvalid("blobs must be CID-shaped")
        checkSealedRecord(input.record)?.let { return@post call.respondComInvalidRecord(it) }
        val write =
            SpaceRecordWrite(
                accountId = account.id.toJavaUUID(),
                space = space.uri,
                author = space.authority,
                rkey = input.rkey,
                record = input.record,
                blobs = blobs,
                swapCid = null,
                createOnly = true,
                quota = quota?.spaceQuota(account.id.toJavaUUID()),
                identityEpoch = account.identityEpoch,
            )
        val stored =
            try {
                store.put(write)
            } catch (e: IdentityWriteRefusedException) {
                val refused = blobFailureResponse(e)
                return@post call.respond(refused.status, refused.body)
            } catch (e: SpaceSwapException) {
                return@post call.respondComSwapConflict(e)
            } catch (e: SpaceQuotaExceededException) {
                return@post call.respondSpaceQuotaExceeded(e)
            } catch (e: SpaceInvalidRecordException) {
                return@post call.respondComInvalidRecord(e.reason)
            } catch (e: SpaceMissingBlobException) {
                return@post call.respondComInvalidRecord(e.message ?: "The record refers to a missing blob")
            }
        call.respond(
            SpaceCreateRecordOutput(
                uri = "${space.uri}/${Sealed.TYPE}/${input.rkey}",
                cid = stored.cid,
                seq = stored.seq,
            ),
        )
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun Route.applyWritesRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
    quota: EntitlementEnforcer?,
) {
    post("/com.atproto.space.applyWrites", XrpcComAtprotoSpaceDocs.applyWrites) {
        val (account, store) = gate.admit(call, records, SpaceBudget.RECORD_WRITES) ?: return@post
        if (!gate.writable(call, account)) return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_RECORD_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input = decodeComSpaceOrNull<SpaceApplyWritesInput>(bytes) ?: return@post call.respondInvalid("Invalid applyWrites input")
        val space = call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
        if (input.writes.isEmpty() || input.writes.size > MAX_APPLY_WRITES) {
            return@post call.respondInvalid("writes must contain 1 to $MAX_APPLY_WRITES items")
        }
        for (item in input.writes) {
            val validationError = validateApplyWrite(item)
            if (validationError != null) return@post call.respondComInvalidRecord(validationError)
        }
        val accountQuota = quota?.spaceQuota(account.id.toJavaUUID())
        val results = ArrayList<SpaceApplyWriteResultOutput>(input.writes.size)
        var lastSeq = 0L
        try {
            for (item in input.writes) {
                val result = executeApplyWrite(store, account, space, item, accountQuota)
                lastSeq = result.seq
                results += result
            }
        } catch (e: IdentityWriteRefusedException) {
            val refused = blobFailureResponse(e)
            return@post call.respond(refused.status, refused.body)
        } catch (e: SpaceSwapException) {
            return@post call.respondComSwapConflict(e)
        } catch (e: SpaceQuotaExceededException) {
            return@post call.respondSpaceQuotaExceeded(e)
        } catch (e: SpaceInvalidRecordException) {
            return@post call.respondComInvalidRecord(e.reason)
        } catch (e: SpaceMissingBlobException) {
            return@post call.respondComInvalidRecord(e.message ?: "The record refers to a missing blob")
        }
        call.respond(SpaceApplyWritesOutput(results = results, seq = lastSeq))
    }
}

@OptIn(ExperimentalUuidApi::class)
private suspend fun executeApplyWrite(
    store: SpaceStore,
    account: Account,
    space: SpaceRef,
    item: SpaceApplyWriteItem,
    accountQuota: SpaceQuota?,
): SpaceApplyWriteResultOutput =
    when (item.type) {
        WRITE_CREATE, WRITE_UPDATE -> {
            val stored =
                store.put(
                    SpaceRecordWrite(
                        accountId = account.id.toJavaUUID(),
                        space = space.uri,
                        author = space.authority,
                        rkey = item.rkey,
                        record = requireNotNull(item.value),
                        blobs = item.blobs.orEmpty(),
                        swapCid = item.swapRecord,
                        createOnly = item.type == WRITE_CREATE,
                        quota = accountQuota,
                        identityEpoch = account.identityEpoch,
                    ),
                )
            SpaceApplyWriteResultOutput(
                type = if (item.type == WRITE_CREATE) RESULT_CREATE else RESULT_UPDATE,
                uri = "${space.uri}/${Sealed.TYPE}/${item.rkey}",
                cid = stored.cid,
                seq = stored.seq,
            )
        }

        else -> {
            val seq =
                store.delete(
                    accountId = account.id.toJavaUUID(),
                    space = space.uri,
                    author = space.authority,
                    rkey = item.rkey,
                    swapCid = item.swapRecord,
                    identityEpoch = account.identityEpoch,
                )
            SpaceApplyWriteResultOutput(type = RESULT_DELETE, seq = seq)
        }
    }

private fun validateApplyWrite(item: SpaceApplyWriteItem): String? {
    if (item.collection != Sealed.TYPE) return "Only ${Sealed.TYPE} records can be stored in a space"
    if (!isComRecordKey(item.rkey)) return "rkey must be a record key"
    if (item.swapRecord?.let(::isCid) == false) return "swapRecord must be CID-shaped"
    return when (item.type) {
        WRITE_CREATE, WRITE_UPDATE -> {
            val value = item.value ?: return "value is required for create/update writes"
            val blobs = item.blobs.orEmpty()
            if (blobs.size > MAX_WRITTEN_BLOBS) return "A record can refer to at most $MAX_WRITTEN_BLOBS blobs"
            if (!blobs.all(::isCid)) return "blobs must be CID-shaped"
            checkSealedRecord(value)
        }

        WRITE_DELETE -> {
            null
        }

        else -> {
            "Unsupported write type: ${item.type}"
        }
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun Route.clearRecordsRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    post("/com.atproto.space.clearRecords", XrpcComAtprotoSpaceDocs.clearRecords) {
        val (account, store) = gate.admit(call, records, SpaceBudget.RECORD_WRITES) ?: return@post
        if (!gate.writable(call, account)) return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_DELETE_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input = decodeComSpaceOrNull<SpaceClearRecordsInput>(bytes) ?: return@post call.respondInvalid("Invalid clearRecords input")
        val space = call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
        if (input.collection != null && input.collection != Sealed.TYPE) {
            return@post call.respondInvalid("Only ${Sealed.TYPE} records can be stored in a space")
        }
        val liveKeys = ArrayList<String>()
        var since = 0L
        var lastSeq = 0L
        while (true) {
            val page = store.changes(space.uri, space.authority, since, MAX_SPACE_CHANGES_LIMIT)
            page.changes.forEach { change ->
                if (!change.deleted) liveKeys += change.rkey
            }
            lastSeq = maxOf(lastSeq, page.cursor)
            if (!page.hasMore) break
            since = page.cursor
        }
        var deletedCount = 0
        try {
            liveKeys.forEach { rkey ->
                lastSeq =
                    maxOf(
                        lastSeq,
                        store.delete(
                            accountId = account.id.toJavaUUID(),
                            space = space.uri,
                            author = space.authority,
                            rkey = rkey,
                            swapCid = null,
                            identityEpoch = account.identityEpoch,
                        ),
                    )
                deletedCount++
            }
        } catch (e: IdentityWriteRefusedException) {
            val refused = blobFailureResponse(e)
            return@post call.respond(refused.status, refused.body)
        }
        call.respond(SpaceClearRecordsOutput(deletedCount = deletedCount, seq = lastSeq))
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun Route.authorizeSpaceSyncRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    post("/com.atproto.space.authorizeSpaceSync", XrpcComAtprotoSpaceDocs.authorizeSpaceSync) {
        val (account, store) = gate.admit(call, records, SpaceBudget.READS) ?: return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_DELETE_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input =
            decodeComSpaceOrNull<AuthorizeSpaceSyncInput>(bytes)
                ?: return@post call.respondInvalid("Invalid authorizeSpaceSync input")
        val space = call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
        val cursor = latestSeq(store, space)
        val expiresAt = (Clock.System.now() + SYNC_AUTH_TTL).toString()
        call.respond(
            AuthorizeSpaceSyncOutput(
                space = space.uri,
                authority = space.authority,
                authorized = true,
                authorizationId = Uuid.random().toString(),
                cursor = cursor,
                expiresAt = expiresAt,
                maxChangesLimit = MAX_SPACE_CHANGES_LIMIT,
            ),
        )
    }
}

private fun Route.confirmRegistrationRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    post("/com.atproto.space.confirmRegistration", XrpcComAtprotoSpaceDocs.confirmRegistration) {
        val (account, store) = gate.admit(call, records, SpaceBudget.READS) ?: return@post
        val bytes = call.receiveBytesUpTo(MAX_SPACE_DELETE_REQUEST_BYTES) ?: return@post call.respondPayloadTooLarge()
        val input =
            decodeComSpaceOrNull<ConfirmRegistrationInput>(bytes)
                ?: return@post call.respondInvalid("Invalid confirmRegistration input")
        val space = call.ownSpace(input.space, account, SPACE_RECORD_NOT_FOUND) ?: return@post
        val cursor = latestSeq(store, space)
        call.respond(
            ConfirmRegistrationOutput(
                space = space.uri,
                authority = space.authority,
                registered = true,
                confirmedAt = Clock.System.now().toString(),
                cursor = cursor,
            ),
        )
    }
}

private fun Route.getSpaceRecordRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    get("/com.atproto.space.getRecord", XrpcComAtprotoSpaceDocs.getRecord) {
        val (account, store) = gate.admit(call, records, SpaceBudget.READS) ?: return@get
        val space = call.ownSpace(call.request.queryParameters["space"], account, SPACE_RECORD_NOT_FOUND) ?: return@get
        val collection = call.request.queryParameters["collection"] ?: Sealed.TYPE
        if (collection != Sealed.TYPE) return@get call.respondInvalid("Only ${Sealed.TYPE} records can be stored in a space")
        val rkey =
            call.request.queryParameters["rkey"]?.takeIf(::isComRecordKey)
                ?: return@get call.respondInvalid("rkey must be a record key")
        val stored = store.get(space.uri, space.authority, rkey) ?: return@get call.respondMissing(SPACE_RECORD_NOT_FOUND)
        call.respond(
            SpaceGetRecordOutput(
                uri = "${space.uri}/${Sealed.TYPE}/$rkey",
                cid = stored.cid,
                seq = stored.seq,
                value = stored.record.toSealedEnvelope(),
            ),
        )
    }
}

private fun Route.listSpaceRecordsRoute(
    records: SpaceStore?,
    gate: ComSpaceGate,
) {
    get("/com.atproto.space.listRecords", XrpcComAtprotoSpaceDocs.listRecords) {
        val (account, store) = gate.admit(call, records, SpaceBudget.READS) ?: return@get
        val space = call.ownSpace(call.request.queryParameters["space"], account, SPACE_RECORD_NOT_FOUND) ?: return@get
        val collection = call.request.queryParameters["collection"] ?: Sealed.TYPE
        if (collection != Sealed.TYPE) return@get call.respondInvalid("Only ${Sealed.TYPE} records can be stored in a space")
        val sinceParam = call.request.queryParameters["since"] ?: call.request.queryParameters["cursor"]
        val since =
            sinceParam?.let { param ->
                param.toLongOrNull()?.takeIf { it >= 0 } ?: return@get call.respondInvalid("since must be a whole number, 0 or more")
            } ?: 0L
        val limit =
            call.request.queryParameters["limit"]?.let { param ->
                param.toIntOrNull()?.takeIf { it in 1..MAX_SPACE_CHANGES_LIMIT }
                    ?: return@get call.respondInvalid("limit must be a whole number from 1 to $MAX_SPACE_CHANGES_LIMIT")
            } ?: DEFAULT_LIST_LIMIT
        val page =
            try {
                store.changes(space.uri, space.authority, since, limit)
            } catch (_: SpaceCursorTooOldException) {
                return@get call.respond(
                    HttpStatusCode.BadRequest,
                    PdsErrorResponse(SPACE_CURSOR_TOO_OLD, "Deletions after this cursor were purged; list again from 0"),
                )
            }
        val ops =
            page.changes.map {
                SpaceListOpOutput(rkey = it.rkey, seq = it.seq, deleted = it.deleted, cid = it.cid, value = it.record?.toSealedEnvelope())
            }
        call.respond(SpaceListRecordsOutput(ops = ops, cursor = page.cursor, hasMore = page.hasMore))
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun Route.uploadSpaceBlobRoute(
    blobs: SpaceObjects?,
    gate: ComSpaceGate,
    quota: EntitlementEnforcer?,
    maxBlobBytes: Long,
) {
    post("/com.atproto.space.uploadBlob", XrpcComAtprotoSpaceDocs.uploadBlob) {
        try {
            val (account, objects) = gate.authorize(call, blobs) ?: return@post
            if (!gate.writable(call, account)) return@post
            val space = call.ownSpace(call.request.queryParameters["space"], account, BLOB_NOT_FOUND) ?: return@post
            val declared =
                call.request.headers[HttpHeaders.ContentLength]
                    ?.toLongOrNull()
                    ?.takeIf { it >= 0 }
                    ?: return@post call.respondLengthRequired()
            if (declared > maxBlobBytes) {
                return@post call.respond(
                    HttpStatusCode.PayloadTooLarge,
                    PdsErrorResponse("BlobTooLarge", "Blobs can be at most $maxBlobBytes bytes"),
                )
            }
            val slot = objects.transfers.tryStreamedUpload() ?: return@post call.respondServerBusy(objects.transfers.limits)
            try {
                if (!gate.spend(call, account, SpaceBudget.BLOB_UPLOADS)) return@post
                val ownerId = account.id.toJavaUUID()
                val limit = quota?.spaceQuota(ownerId)
                val reservation =
                    limit?.let {
                        try {
                            objects.store.reserveUpload(ownerId, declared, it, account.identityEpoch)
                        } catch (e: SpaceQuotaExceededException) {
                            return@post call.respondSpaceQuotaExceeded(e)
                        }
                    }
                try {
                    call.storeComSpaceBlob(objects, ownerId, account.identityEpoch, space.uri, declared, limit, reservation)
                } finally {
                    reservation?.let { held ->
                        withContext(NonCancellable) {
                            try {
                                objects.store.releaseUpload(held)
                            } catch (_: IdentityWriteRefusedException) {
                                Napier.w("Upload reservation retained for maintenance")
                            }
                        }
                    }
                }
            } finally {
                slot.release()
            }
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (failure: Exception) {
            call.respondForBlobError(failure)
        }
    }
}

@OptIn(ExperimentalUuidApi::class)
private suspend fun ApplicationCall.storeComSpaceBlob(
    objects: SpaceObjects,
    ownerId: UUID,
    identityEpoch: Long,
    space: String,
    declared: Long,
    quota: SpaceQuota?,
    reservation: SpaceUploadReservation?,
) {
    val idleTimeout = objects.transfers.limits.idleTimeout
    val request = LogDateBlobStreamRequest(ownerId, LogDateBlobNamespace.SPACE, Uuid.random().toString(), SPACE_BLOB_MIME)
    val upload = withContext(Dispatchers.IO) { objects.uploads.begin(ownerId, identityEpoch, space, objects.storage, request) }
    val writer = withContext(Dispatchers.IO) { objects.storage.openBlobWriter(request) }
    val received =
        try {
            streamSpaceBlob(writer, limit = declared, idleTimeout = idleTimeout)
                ?.takeIf { it.size == declared }
                .also { if (it != null) withContext(Dispatchers.IO) { writer.commit() } }
        } catch (error: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { objects.uploads.discard(upload, writer, objects.storage) }.exceptionOrNull()?.let(error::addSuppressed)
            }
            if (error is SpaceTransferStalledException) {
                return respond(
                    HttpStatusCode.RequestTimeout,
                    PdsErrorResponse(UPLOAD_STALLED, "The upload sent nothing for too long; send it again"),
                )
            }
            throw error
        }
    if (received == null) {
        objects.uploads.discard(upload, writer, objects.storage)
        return respondInvalid("The body must be exactly as long as its Content-Length")
    }
    val path = writer.storagePath
    val blob = SpaceBlob(cid = received.cid, mimeType = SPACE_BLOB_MIME, size = received.size, storagePath = path)
    val stored =
        registerComSpaceBlob(objects, upload, ownerId, identityEpoch, space, blob, path, quota, reservation) ?: return
    if (upload == null && stored.storagePath != path) withContext(Dispatchers.IO) { objects.storage.deleteBlobIfExists(path) }
    respond(
        UploadBlobOutput(
            blob = Blob(ref = CidLink(cid = Cid.require(stored.cid)), mimeType = stored.mimeType, size = stored.size),
        ),
    )
}

private suspend fun ApplicationCall.registerComSpaceBlob(
    objects: SpaceObjects,
    upload: ObjectUpload?,
    ownerId: UUID,
    identityEpoch: Long,
    space: String,
    blob: SpaceBlob,
    path: String,
    quota: SpaceQuota?,
    reservation: SpaceUploadReservation?,
): SpaceBlob? =
    try {
        objects.uploads.register(upload, objects.storage) {
            if (upload == null) {
                objects.store.putBlob(ownerId, space, blob, quota, reservation, identityEpoch)
            } else {
                objects.store.putAdmittedBlob(ownerId, space, blob, upload.id, quota, reservation, upload.origin.identityEpoch)
            }
        }
    } catch (error: Throwable) {
        if (upload == null) {
            withContext(NonCancellable + Dispatchers.IO) {
                val saved = runCatching { objects.store.getBlob(space, blob.cid)?.storagePath == path }.getOrNull()
                if (saved == false) {
                    runCatching { objects.storage.deleteBlobIfExists(path) }.exceptionOrNull()?.let(error::addSuppressed)
                }
            }
        }
        when (error) {
            is SpaceQuotaExceededException -> {
                respondSpaceQuotaExceeded(error)
                null
            }

            is SpaceBlobPurgingException -> {
                respondServerBusy(objects.transfers.limits, "This upload is temporarily unavailable.")
                null
            }

            else -> {
                throw error
            }
        }
    }

private fun Route.getSpaceBlobRoute(
    blobs: SpaceObjects?,
    gate: ComSpaceGate,
) {
    get("/com.atproto.space.getBlob", XrpcComAtprotoSpaceDocs.getBlob) {
        val (account, objects) = gate.authorize(call, blobs) ?: return@get
        val space = call.ownSpace(call.request.queryParameters["space"], account, BLOB_NOT_FOUND) ?: return@get
        val cid = call.request.queryParameters["cid"]?.takeIf(::isCid) ?: return@get call.respondInvalid("cid must be CID-shaped")
        val slot = objects.transfers.tryDownload() ?: return@get call.respondServerBusy(objects.transfers.limits)
        val stream =
            try {
                if (!gate.spend(call, account, SpaceBudget.READS)) return@get slot.release()
                val blob = objects.store.getBlob(space.uri, cid)
                blob?.let { withContext(Dispatchers.IO) { objects.storage.openBlob(it.storagePath) } }
            } catch (error: Throwable) {
                slot.release()
                throw error
            }
        if (stream == null) {
            slot.release()
            return@get call.respondMissing(BLOB_NOT_FOUND)
        }
        val content = SpaceBlobContent(stream, slot, objects.transfers.limits.idleTimeout)
        try {
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(content)
        } catch (error: Throwable) {
            withContext(NonCancellable) { content.release() }
            throw error
        }
    }
}

private suspend fun latestSeq(
    store: SpaceStore,
    space: SpaceRef,
): Long {
    var cursor = 0L
    while (true) {
        val page = store.changes(space.uri, space.authority, cursor, MAX_SPACE_CHANGES_LIMIT)
        cursor = maxOf(cursor, page.cursor)
        if (!page.hasMore) return cursor
    }
}

private fun isComRecordKey(value: String): Boolean = RecordKey.parse(value).isSuccess

private suspend fun ApplicationCall.receiveBytesUpTo(limit: Long): ByteArray? {
    val declared = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    if (declared != null && declared > limit) return null
    val bytes = receiveChannel().readBuffer(limit + 1).readByteArray()
    return bytes.takeIf { it.size <= limit }
}

private inline fun <reified T> decodeComSpaceOrNull(bytes: ByteArray): T? =
    try {
        comSpaceJson.decodeFromString<T>(bytes.decodeToString())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

private fun JsonObject.toSealedEnvelope(): Sealed = comSpaceJson.decodeFromJsonElement(this)

private suspend fun ApplicationCall.respondPayloadTooLarge() =
    respond(HttpStatusCode.PayloadTooLarge, PdsErrorResponse("RecordTooLarge", "The request is too large"))

private suspend fun ApplicationCall.respondComInvalidRecord(reason: String) =
    respond(HttpStatusCode.BadRequest, PdsErrorResponse("InvalidRecord", reason))

private suspend fun ApplicationCall.respondComSwapConflict(error: SpaceSwapException) =
    respond(HttpStatusCode.Conflict, PdsErrorResponse("InvalidSwap", error.message ?: "The record changed"))

private suspend fun ApplicationCall.respondDpopAuthRequired(
    message: String,
    dpopError: String,
): Account? {
    response.headers.append(HttpHeaders.WWWAuthenticate, "DPoP error=\"$dpopError\"")
    respond(HttpStatusCode.Unauthorized, PdsErrorResponse("AuthRequired", message))
    return null
}

private fun ApplicationCall.absoluteRequestUrl(): String {
    val origin = request.origin
    val host =
        if (origin.serverPort == DEFAULT_HTTPS_PORT || origin.serverPort == DEFAULT_HTTP_PORT) {
            origin.serverHost
        } else {
            "${origin.serverHost}:${origin.serverPort}"
        }
    return "${origin.scheme}://$host${request.path()}"
}
