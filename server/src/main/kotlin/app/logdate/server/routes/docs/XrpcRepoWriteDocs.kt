package app.logdate.server.routes.docs

import app.logdate.server.openapi.ApiTags
import app.logdate.server.routes.ApplyWritesInput
import app.logdate.server.routes.CreateRecordInput
import app.logdate.server.routes.DeleteRecordInput
import app.logdate.server.routes.ErrorCase
import app.logdate.server.routes.PutRecordInput
import app.logdate.server.routes.bearerOrDpopOperation
import app.logdate.server.routes.jsonBody
import app.logdate.server.routes.ok
import app.logdate.server.routes.pdsError
import io.github.smiley4.ktoropenapi.config.RouteConfig
import io.ktor.http.HttpStatusCode
import studio.hypertext.atproto.pds.ApplyWriteOp
import studio.hypertext.atproto.pds.ApplyWriteResult
import studio.hypertext.atproto.pds.ApplyWritesResponse
import studio.hypertext.atproto.pds.CommitMeta
import studio.hypertext.atproto.pds.DeleteRecordResponse
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.RepoValidationStatus
import studio.hypertext.atproto.repo.RepoWriteResult
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import studio.hypertext.atproto.syntax.Tid

/**
 * Documentation for the repository write XRPC methods in `XrpcRepoWriteRoutes.kt`; reads and blobs
 * live in [XrpcRepoDocs].
 */
internal object XrpcRepoWriteDocs {
    private val insufficientScope =
        ErrorCase(
            "InsufficientScope",
            "The caller is an app signed in through OAuth with only the `atproto` scope, which confirms the identity and " +
                "nothing more. Reading or writing the repository also needs `transition:generic`.",
            "This app was only granted the atproto scope, which does not include the repository",
        )
    private val closedCollection =
        ErrorCase(
            "Forbidden",
            "The caller is an app signed in through OAuth and the collection is not open to apps. No collection is open " +
                "yet; the LogDate journal (`studio.hypertext.logdate.*` and `app.logdate.*`) never will be.",
            "Apps signed in through OAuth cannot write to this collection",
        )

    val createRecord: RouteConfig.() -> Unit = {
        bearerOrDpopOperation(
            "createRecord",
            ApiTags.XRPC,
            "Create a record",
            """
            `com.atproto.repo.createRecord`. Writes a new record into a collection of your own repository
            and returns its URI and CID. Omit `rkey` to let the server choose a key. Send `swapCommit` with
            the commit CID you last saw to fail instead of writing over a change you have not seen.

            Authenticate with either a LogDate access token (`Authorization: Bearer`) or an OAuth token
            (`Authorization: DPoP` plus a `DPoP` proof). The `repo` must be your own DID or handle. An app
            signed in through OAuth needs the `transition:generic` scope and may only write a collection open to
            apps. None is open yet, and the LogDate journal never will be.
            """,
        )
        request {
            jsonBody(
                CreateRecordInput(repo = DocExamples.DID, collection = Nsid.require(COLLECTION), record = record),
                "Where to write and what. `record` is the record's JSON, including `\$type`.",
            )
        }
        response {
            ok("The record was written.", RepoWriteResult(uri = recordUri, cid = CID, validationStatus = RepoValidationStatus.VALID))
            pdsError(
                HttpStatusCode.BadRequest,
                ErrorCase(
                    "InvalidRequest",
                    "The repo is unknown or the collection is not one this server stores. A body that is not valid JSON for this method answers `400` with an empty body instead.",
                    "Invalid repo",
                ),
                invalidSwap,
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, repoMismatch, insufficientScope, closedCollection)
            notConfigured()
        }
    }

    val putRecord: RouteConfig.() -> Unit = {
        bearerOrDpopOperation(
            "putRecord",
            ApiTags.XRPC,
            "Create or replace a record",
            """
            `com.atproto.repo.putRecord`. Writes a record under a key you choose, creating or replacing it.
            `swapRecord` (the record's current CID) and `swapCommit` let you refuse to overwrite a version you
            have not seen. Same authentication and ownership rules as **Create a record**.
            """,
        )
        request {
            jsonBody(
                PutRecordInput(
                    repo = DocExamples.DID,
                    collection = Nsid.require(COLLECTION),
                    recordKey = RecordKey.require(RKEY),
                    record = record,
                    swapRecord = CID,
                ),
                "Where to write, the key, and the record's JSON.",
            )
        }
        response {
            ok("The record was written.", RepoWriteResult(uri = recordUri, cid = CID, validationStatus = RepoValidationStatus.VALID))
            pdsError(
                HttpStatusCode.BadRequest,
                ErrorCase(
                    "InvalidRequest",
                    "The repo is unknown or the collection is not one this server stores. A body that is not valid JSON for this method answers `400` with an empty body instead.",
                    "Invalid repo",
                ),
                invalidSwap,
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, repoMismatch, insufficientScope, closedCollection)
            notConfigured()
        }
    }

    val deleteRecord: RouteConfig.() -> Unit = {
        bearerOrDpopOperation(
            "deleteRecord",
            ApiTags.XRPC,
            "Delete a record",
            """
            `com.atproto.repo.deleteRecord`. Removes a record from your repository. `swapRecord` and
            `swapCommit` work as in **Create or replace a record**. Deleting a record that does not exist
            succeeds.
            """,
        )
        request {
            jsonBody(
                DeleteRecordInput(repo = DocExamples.DID, collection = Nsid.require(COLLECTION), recordKey = RecordKey.require(RKEY)),
                "Which record to delete.",
            )
        }
        response {
            ok(
                "The record is gone. Returns the resulting commit metadata when present.",
                DeleteRecordResponse(commit = CommitMeta(cid = Cid.require(COMMIT_CID), rev = Tid.require(REV))),
            )
            pdsError(
                HttpStatusCode.BadRequest,
                ErrorCase(
                    "InvalidRequest",
                    "The repo is unknown or not yours to write. A body that is not valid JSON for this method answers `400` with an empty body instead.",
                    "Invalid repo",
                ),
                invalidSwap,
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, repoMismatch, insufficientScope, closedCollection)
            notConfigured()
        }
    }

    val applyWrites: RouteConfig.() -> Unit = {
        bearerOrDpopOperation(
            "applyWrites",
            ApiTags.XRPC,
            "Apply a batch of record writes",
            """
            `com.atproto.repo.applyWrites`. Applies a batch of create, update, and delete operations to your
            repository atomically. When `swapCommit` is set, the entire batch fails with `InvalidSwap` if the
            current commit CID does not match it. Every operation is checked against the caller's OAuth scope
            before any write executes, and private LogDate journal collections remain permanently blocked from
            third-party OAuth apps.
            """,
        )
        request {
            jsonBody(
                ApplyWritesInput(
                    repo = DocExamples.DID,
                    writes =
                        listOf(
                            ApplyWriteOp.Create(collection = Nsid.require(COLLECTION), value = record),
                        ),
                ),
                "The repository, ordered write operations, and optional `validate` / `swapCommit` guards.",
            )
        }
        response {
            ok(
                "The batch was committed.",
                ApplyWritesResponse(
                    commit = CommitMeta(cid = Cid.require(COMMIT_CID), rev = Tid.require(REV)),
                    results =
                        listOf(
                            ApplyWriteResult.CreateResult(uri = recordUri, cid = CID, validationStatus = RepoValidationStatus.VALID),
                        ),
                ),
            )
            pdsError(
                HttpStatusCode.BadRequest,
                ErrorCase("InvalidRequest", "The repo or one of the write operations is invalid.", "Invalid repo"),
                invalidSwap,
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, repoMismatch, insufficientScope, closedCollection)
            notConfigured()
        }
    }
}
