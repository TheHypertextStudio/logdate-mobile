package app.logdate.server.routes.docs

import app.logdate.lexicon.app.logdate.crypto.Sealed
import app.logdate.lexicon.app.logdate.space.UploadBlobOutput
import app.logdate.server.openapi.ApiTags
import app.logdate.server.routes.AuthorizeSpaceSyncInput
import app.logdate.server.routes.AuthorizeSpaceSyncOutput
import app.logdate.server.routes.ConfirmRegistrationInput
import app.logdate.server.routes.ConfirmRegistrationOutput
import app.logdate.server.routes.CreateSpaceInput
import app.logdate.server.routes.ErrorCase
import app.logdate.server.routes.SpaceApplyWriteItem
import app.logdate.server.routes.SpaceApplyWriteResultOutput
import app.logdate.server.routes.SpaceApplyWritesInput
import app.logdate.server.routes.SpaceApplyWritesOutput
import app.logdate.server.routes.SpaceClearRecordsInput
import app.logdate.server.routes.SpaceClearRecordsOutput
import app.logdate.server.routes.SpaceCreateRecordInput
import app.logdate.server.routes.SpaceCreateRecordOutput
import app.logdate.server.routes.SpaceDescriptorOutput
import app.logdate.server.routes.SpaceGetRecordOutput
import app.logdate.server.routes.SpaceListOpOutput
import app.logdate.server.routes.SpaceListRecordsOutput
import app.logdate.server.routes.bearerOperation
import app.logdate.server.routes.binarySchema
import app.logdate.server.routes.jsonBody
import app.logdate.server.routes.ok
import app.logdate.server.routes.pdsError
import io.github.smiley4.ktoropenapi.config.RequestConfig
import io.github.smiley4.ktoropenapi.config.RouteConfig
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import studio.hypertext.atproto.lexicon.data.Blob
import studio.hypertext.atproto.lexicon.data.Bytes
import studio.hypertext.atproto.lexicon.data.CidLink
import studio.hypertext.atproto.repo.Cid

/** Documentation for the `com.atproto.space.*` XRPC methods in `ComAtprotoSpaceRoutes.kt`. */
internal object XrpcComAtprotoSpaceDocs {
    private const val SPACE_URI = "at:space/${DocExamples.DID}/app.logdate.space.personal/self"
    private const val RECORD_URI = "$SPACE_URI/app.logdate.crypto.sealed/k7ovz5m7eiqdxu6yi3"
    private const val SEALED_RKEY = "k7ovz5m7eiqdxu6yi3"
    private const val BLOB_CID = "bafkreihdwdcefgh4dqkjv67uzcmw7ojee6xedzdetojuzjevtenxquvyku"
    private val sealed =
        Sealed(ciphertext = Bytes(ByteArray(528)), keyId = "ck-2026-09", nonce = Bytes(ByteArray(12)), version = 2)
    private val sealedJson = Json.encodeToJsonElement(Sealed.serializer(), sealed).jsonObject

    private const val OWNER_AUTH =
        "Send either a first-party LogDate access token as `Authorization: Bearer` or an AT Protocol OAuth DPoP " +
            "token carrying the `space`, `space:app.logdate.space.personal`, or `include:app.logdate.authFull` scope. " +
            "Only the owner's personal `self` space is accepted; any other space answers identically to a missing record."

    private val authRequired =
        ErrorCase(
            "AuthRequired",
            "No valid LogDate bearer token or AT Protocol OAuth DPoP token with space permission was presented.",
            "Authentication required",
        )
    private val invalidSpace =
        ErrorCase("InvalidRequest", "The request payload or query parameter is invalid.", "space must be a space URI")
    private val recordNotFound =
        ErrorCase("RecordNotFound", "No live record has that key, or the space isn't yours.", "Not found")
    private val blobNotFound =
        ErrorCase("BlobNotFound", "No blob with that CID exists in the space, or the space isn't yours.", "Not found")
    private val invalidRecord =
        ErrorCase("InvalidRecord", "The record is not a valid sealed envelope or refers to a missing blob.", "Invalid record")
    private val swapConflict =
        ErrorCase("InvalidSwap", "`swapRecord` or create-only precondition did not match the stored record.", "The record changed")
    private val rateLimited =
        ErrorCase(
            "RateLimitExceeded",
            "Too many requests from this account in the last minute. Wait `Retry-After` seconds.",
            "Too many requests",
        )
    private val quotaExceeded =
        ErrorCase("QuotaExceeded", "Storing this write or blob would exceed the account's storage quota.", "Storage quota exceeded")
    private val notEnabled =
        ErrorCase("MethodNotImplemented", "Personal spaces are not enabled on this server.", "Personal spaces are not enabled")
    private val serverBusy =
        ErrorCase("ServerBusy", "This server is at its concurrent transfer limit or holding writes during migration.", "Server busy")
    private val descriptor =
        SpaceDescriptorOutput(
            space = SPACE_URI,
            uri = SPACE_URI,
            authority = DocExamples.DID,
            type = "app.logdate.space.personal",
            skey = "self",
            seq = 42,
        )

    val createSpace: RouteConfig.() -> Unit = {
        bearerOperation(
            "createComAtprotoSpace",
            ApiTags.XRPC,
            "Open or describe your personal space",
            "`com.atproto.space.createSpace`. Returns the descriptor and current sequence number for the owner's " +
                "personal `self` space without creating any shared or third-party spaces. $OWNER_AUTH",
        )
        request {
            jsonBody(
                CreateSpaceInput(type = "app.logdate.space.personal", skey = "self", space = SPACE_URI),
                "Personal space selector.",
            )
        }
        response {
            ok("Descriptor for the owner's personal space.", descriptor)
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    val getSpace: RouteConfig.() -> Unit = {
        bearerOperation(
            "getComAtprotoSpace",
            ApiTags.XRPC,
            "Read your personal space metadata",
            "`com.atproto.space.getSpace`. Returns the canonical `at:space/...` URI, authority DID, type, key, " +
                "and latest sequence number for the authenticated owner's personal space. $OWNER_AUTH",
        )
        request { spaceParameter() }
        response {
            ok("Descriptor for the owner's personal space.", descriptor)
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
        }
    }

    val createRecord: RouteConfig.() -> Unit = {
        bearerOperation(
            "createComAtprotoSpaceRecord",
            ApiTags.XRPC,
            "Create a sealed record in a space",
            "`com.atproto.space.createRecord`. Stores a new `app.logdate.crypto.sealed` envelope if no live record " +
                "exists for `rkey`. Rejects non-sealed collections and missing blob references. $OWNER_AUTH",
        )
        request {
            jsonBody(
                SpaceCreateRecordInput(space = SPACE_URI, rkey = SEALED_RKEY, record = sealedJson),
                "New sealed record.",
            )
        }
        response {
            ok("Created record URI, CID, and sequence number.", SpaceCreateRecordOutput(uri = RECORD_URI, cid = CID, seq = 43))
            pdsError(HttpStatusCode.BadRequest, invalidSpace, invalidRecord, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.PaymentRequired, quotaExceeded)
            pdsError(HttpStatusCode.Conflict, swapConflict)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    val applyWrites: RouteConfig.() -> Unit = {
        bearerOperation(
            "applyComAtprotoSpaceWrites",
            ApiTags.XRPC,
            "Apply batched writes to a space",
            "`com.atproto.space.applyWrites`. Validates and applies up to 200 create, update, or delete writes " +
                "to sealed records in the owner's personal space with optional `swapRecord` checks. $OWNER_AUTH",
        )
        request {
            jsonBody(
                SpaceApplyWritesInput(
                    space = SPACE_URI,
                    writes =
                        listOf(
                            SpaceApplyWriteItem(
                                type = "com.atproto.space.applyWrites#create",
                                rkey = SEALED_RKEY,
                                value = sealedJson,
                            ),
                        ),
                ),
                "Batch of create, update, or delete operations.",
            )
        }
        response {
            ok(
                "Per-write outcomes and the final sequence number.",
                SpaceApplyWritesOutput(
                    results =
                        listOf(
                            SpaceApplyWriteResultOutput(
                                type = "com.atproto.space.applyWrites#createResult",
                                uri = RECORD_URI,
                                cid = CID,
                                seq = 43,
                            ),
                        ),
                    seq = 43,
                ),
            )
            pdsError(HttpStatusCode.BadRequest, invalidSpace, invalidRecord, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.PaymentRequired, quotaExceeded)
            pdsError(HttpStatusCode.Conflict, swapConflict)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    val clearRecords: RouteConfig.() -> Unit = {
        bearerOperation(
            "clearComAtprotoSpaceRecords",
            ApiTags.XRPC,
            "Delete all sealed records in a space",
            "`com.atproto.space.clearRecords`. Deletes every live `app.logdate.crypto.sealed` record in the " +
                "authenticated owner's personal space and reports how many records were removed. $OWNER_AUTH",
        )
        request {
            jsonBody(SpaceClearRecordsInput(space = SPACE_URI), "Space whose sealed records should be cleared.")
        }
        response {
            ok("Number of deleted records and latest sequence number.", SpaceClearRecordsOutput(deletedCount = 3, seq = 46))
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    val authorizeSpaceSync: RouteConfig.() -> Unit = {
        bearerOperation(
            "authorizeComAtprotoSpaceSync",
            ApiTags.XRPC,
            "Authorize sync for your personal space",
            "`com.atproto.space.authorizeSpaceSync`. Confirms the caller may sync the owner's personal space and " +
                "returns a short-lived authorization identifier, cursor, and page size limit. $OWNER_AUTH",
        )
        request {
            jsonBody(AuthorizeSpaceSyncInput(space = SPACE_URI), "Sync authorization request.")
        }
        response {
            ok(
                "Sync authorization details.",
                AuthorizeSpaceSyncOutput(
                    space = SPACE_URI,
                    authority = DocExamples.DID,
                    authorized = true,
                    authorizationId = "9f18c7d4-2231-4f88-9d21-6c5d4e3f2a10",
                    cursor = 42,
                    expiresAt = "2026-12-29T10:00:00Z",
                    maxChangesLimit = 500,
                ),
            )
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
        }
    }

    val confirmRegistration: RouteConfig.() -> Unit = {
        bearerOperation(
            "confirmComAtprotoSpaceRegistration",
            ApiTags.XRPC,
            "Confirm space registration on this server",
            "`com.atproto.space.confirmRegistration`. Confirms that the authenticated owner's personal space is " +
                "registered on this server and returns the confirmation timestamp and current cursor. $OWNER_AUTH",
        )
        request {
            jsonBody(ConfirmRegistrationInput(space = SPACE_URI), "Registration confirmation request.")
        }
        response {
            ok(
                "Registration confirmation details.",
                ConfirmRegistrationOutput(
                    space = SPACE_URI,
                    authority = DocExamples.DID,
                    registered = true,
                    confirmedAt = "2026-12-29T09:45:00Z",
                    cursor = 42,
                ),
            )
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
        }
    }

    val getRecord: RouteConfig.() -> Unit = {
        bearerOperation(
            "getComAtprotoSpaceRecord",
            ApiTags.XRPC,
            "Fetch a sealed record from a space",
            "`com.atproto.space.getRecord`. Returns one live `app.logdate.crypto.sealed` record with its canonical " +
                "record URI, CID, and sequence number. $OWNER_AUTH",
        )
        request {
            spaceParameter()
            queryParameter<String>("collection") {
                description = "Record collection; defaults to `app.logdate.crypto.sealed`."
                required = false
            }
            queryParameter<String>("rkey") {
                description = "The sealed record's key."
                required = true
                example("Example") { value = SEALED_RKEY }
            }
        }
        response {
            ok("The stored sealed record.", SpaceGetRecordOutput(uri = RECORD_URI, cid = CID, seq = 42, value = sealed))
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
        }
    }

    val listRecords: RouteConfig.() -> Unit = {
        bearerOperation(
            "listComAtprotoSpaceRecords",
            ApiTags.XRPC,
            "List sealed record changes in a space",
            "`com.atproto.space.listRecords`. Lists writes and deletions after `since` (or `cursor`), oldest first, " +
                "returning the latest state of each key along with the next cursor. $OWNER_AUTH",
        )
        request {
            spaceParameter()
            queryParameter<String>("collection") {
                description = "Record collection; defaults to `app.logdate.crypto.sealed`."
                required = false
            }
            queryParameter<Long>("since") {
                description = "Return changes after this sequence number. Defaults to 0."
                required = false
            }
            queryParameter<Long>("cursor") {
                description = "Alias for `since` for compatibility with ATProto paging clients."
                required = false
            }
            queryParameter<Int>("limit") {
                description = "Maximum changes per page (1 to 500, defaults to 200)."
                required = false
            }
        }
        response {
            ok(
                "Page of space record changes.",
                SpaceListRecordsOutput(
                    ops = listOf(SpaceListOpOutput(rkey = SEALED_RKEY, seq = 42, deleted = false, cid = CID, value = sealed)),
                    cursor = 42,
                    hasMore = false,
                ),
            )
            pdsError(HttpStatusCode.BadRequest, invalidSpace, recordNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
        }
    }

    val uploadBlob: RouteConfig.() -> Unit = {
        bearerOperation(
            "uploadComAtprotoSpaceBlob",
            ApiTags.XRPC,
            "Upload an encrypted blob to a space",
            "`com.atproto.space.uploadBlob`. Streams an encrypted file into the owner's personal space and returns " +
                "its ATProto blob reference. Requires `Content-Length` up to 100 MiB. $OWNER_AUTH",
        )
        request {
            spaceParameter()
            body(binarySchema()) {
                description = "Encrypted blob bytes, at most 100 MiB."
                required = true
                mediaTypes(ContentType.Application.OctetStream)
            }
        }
        response {
            ok(
                "Stored blob reference.",
                UploadBlobOutput(
                    blob = Blob(ref = CidLink(cid = Cid.require(BLOB_CID)), mimeType = "application/octet-stream", size = 2_483_113),
                ),
            )
            pdsError(HttpStatusCode.BadRequest, invalidSpace, blobNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.PaymentRequired, quotaExceeded)
            pdsError(HttpStatusCode.LengthRequired, ErrorCase("LengthRequired", "Send `Content-Length`.", "Content-Length required"))
            pdsError(HttpStatusCode.PayloadTooLarge, ErrorCase("BlobTooLarge", "Blob exceeds 100 MiB.", "Blob too large"))
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    val getBlob: RouteConfig.() -> Unit = {
        bearerOperation(
            "getComAtprotoSpaceBlob",
            ApiTags.XRPC,
            "Download an encrypted blob from a space",
            "`com.atproto.space.getBlob`. Streams the encrypted bytes of a blob stored in the owner's personal " +
                "space with `Cache-Control: private, no-store`. $OWNER_AUTH",
        )
        request {
            spaceParameter()
            queryParameter<String>("cid") {
                description = "The blob's CID."
                required = true
                example("Example") { value = BLOB_CID }
            }
        }
        response {
            code(HttpStatusCode.OK) {
                description = "Encrypted blob bytes."
                body(binarySchema()) { mediaTypes(ContentType.Application.OctetStream) }
            }
            pdsError(HttpStatusCode.BadRequest, invalidSpace, blobNotFound)
            pdsError(HttpStatusCode.Unauthorized, authRequired)
            pdsError(HttpStatusCode.TooManyRequests, rateLimited)
            pdsError(HttpStatusCode.NotImplemented, notEnabled)
            pdsError(HttpStatusCode.ServiceUnavailable, serverBusy)
        }
    }

    private fun RequestConfig.spaceParameter() {
        queryParameter<String>("space") {
            description = "Personal space URI (`at:space/{did}/app.logdate.space.personal/self` or legacy `at://` form)."
            required = true
            example("Example") { value = SPACE_URI }
        }
    }
}
