package app.logdate.server.routes.docs

import app.logdate.server.openapi.ApiTags
import app.logdate.server.routes.CheckAccountStatusResponse
import app.logdate.server.routes.DeactivateAccountRequest
import app.logdate.server.routes.ErrorCase
import app.logdate.server.routes.ListMissingBlobsResponse
import app.logdate.server.routes.MissingBlobRecord
import app.logdate.server.routes.RecommendedDidCredentialsResponse
import app.logdate.server.routes.ReserveSigningKeyRequest
import app.logdate.server.routes.ReserveSigningKeyResponse
import app.logdate.server.routes.SignPlcOperationRequest
import app.logdate.server.routes.SignPlcOperationResponse
import app.logdate.server.routes.SubmitPlcOperationRequest
import app.logdate.server.routes.bearerOperation
import app.logdate.server.routes.jsonBody
import app.logdate.server.routes.ok
import app.logdate.server.routes.pdsError
import io.github.smiley4.ktoropenapi.config.RouteConfig
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import studio.hypertext.atproto.pds.EmptyPdsResponse
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcService

private val migrationForbidden =
    ErrorCase(
        "Forbidden",
        "Third-party OAuth apps cannot run account migration or PLC signing operations. Use a first-party account bearer token.",
        "Closed to OAuth apps",
    )

private val migrationInvalidRequest =
    ErrorCase(
        "InvalidRequest",
        "The request body or query parameter is invalid, or the account does not satisfy the migration precondition.",
        "Invalid request",
    )

private val examplePlcService =
    PlcService(
        type = "AtprotoPersonalDataServer",
        endpoint = "https://logdate.app",
    )

private val examplePlcOperation =
    PlcOperation(
        prev = COMMIT_CID,
        rotationKeys = listOf("did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
        verificationMethods = mapOf("atproto" to "did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
        alsoKnownAs = listOf("at://${DocExamples.HANDLE}"),
        services = mapOf("atproto_pds" to examplePlcService),
        sig = "example-signature",
    )

/**
 * Hand-written documentation for the repository and account lifecycle migration endpoints in
 * `XrpcMigrationRoutes.kt`. Identity and PLC signing docs live in [XrpcMigrationIdentityDocs].
 */
internal object XrpcMigrationDocs {
    val importRepo: RouteConfig.() -> Unit = {
        bearerOperation(
            "importRepo",
            ApiTags.XRPC,
            "Import a repository CAR archive",
            """
            `com.atproto.repo.importRepo`. Validates and imports a CAR v1 archive belonging to the
            authenticated account's DID. Private LogDate collections are rejected before any block
            is persisted.
            """,
        )
        request {
            body<ByteArray> {
                mediaTypes = setOf(ContentType("application", "vnd.ipld.car"), ContentType.Application.OctetStream)
                description = "CAR v1 archive containing a single root commit and all referenced MST and record blocks."
                required = true
            }
        }
        response {
            ok("The archive was validated and imported.", EmptyPdsResponse())
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val listMissingBlobs: RouteConfig.() -> Unit = {
        bearerOperation(
            "listMissingBlobs",
            ApiTags.XRPC,
            "List missing imported blobs",
            """
            `com.atproto.repo.listMissingBlobs`. Lists blob CIDs referenced by records in the
            authenticated account's repository that have not yet been uploaded to blob storage.
            """,
        )
        request {
            queryParameter<Int>("limit") {
                description = "Maximum number of blob records to return (1–1000, defaults to 500)."
                required = false
            }
            queryParameter<String>("cursor") {
                description = "CID cursor from the previous page."
                required = false
            }
        }
        response {
            ok(
                "Missing blobs for the account repository.",
                ListMissingBlobsResponse(
                    cursor = null,
                    blobs = listOf(MissingBlobRecord(cid = CID, recordUri = recordUri.toString())),
                ),
            )
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val activateAccount: RouteConfig.() -> Unit = {
        bearerOperation(
            "activateAccount",
            ApiTags.XRPC,
            "Activate a hosted account",
            """
            `com.atproto.server.activateAccount`. Marks the authenticated account as active on this
            PDS after an inbound migration completes.
            """,
        )
        response {
            ok("The account is active.", EmptyPdsResponse())
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val deactivateAccount: RouteConfig.() -> Unit = {
        bearerOperation(
            "deactivateAccount",
            ApiTags.XRPC,
            "Deactivate a hosted account",
            """
            `com.atproto.server.deactivateAccount`. Marks the authenticated account as deactivated
            during outbound migration and optionally records a `deleteAfter` timestamp.
            """,
        )
        request {
            jsonBody(
                DeactivateAccountRequest(deleteAfter = DocExamples.ISO_NOW),
                "Optional timestamp after which deactivated data may be scheduled for removal.",
            )
        }
        response {
            ok("The account is deactivated.", EmptyPdsResponse())
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val checkAccountStatus: RouteConfig.() -> Unit = {
        bearerOperation(
            "checkAccountStatus",
            ApiTags.XRPC,
            "Check account migration status",
            """
            `com.atproto.server.checkAccountStatus`. Reports activation state, repository head,
            block and record counts, and blob import progress for the authenticated account.
            """,
        )
        response {
            ok(
                "Current migration status for the account.",
                CheckAccountStatusResponse(
                    activated = true,
                    validDid = true,
                    repoCommit = COMMIT_CID,
                    repoRev = REV,
                    repoBlocks = 4,
                    indexedRecords = 2,
                    privateStateValues = 0,
                    expectedBlobs = 1,
                    importedBlobs = 1,
                ),
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val reserveSigningKey: RouteConfig.() -> Unit = {
        bearerOperation(
            "reserveSigningKey",
            ApiTags.XRPC,
            "Reserve a signing key for migration",
            """
            `com.atproto.server.reserveSigningKey`. Ensures an active signing key exists for the
            authenticated account and returns its `did:key` representation for PLC credentials.
            """,
        )
        request {
            jsonBody(
                ReserveSigningKeyRequest(did = DocExamples.DID),
                "Optional DID being imported; if present it must match the authenticated account.",
            )
        }
        response {
            ok(
                "The reserved signing key as a `did:key`.",
                ReserveSigningKeyResponse(signingKey = "did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
            )
            pdsError(HttpStatusCode.Conflict, migrationInvalidRequest)
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }
}

/**
 * Hand-written documentation for the identity and PLC signing migration endpoints in
 * `XrpcMigrationRoutes.kt`.
 */
internal object XrpcMigrationIdentityDocs {
    val getRecommendedDidCredentials: RouteConfig.() -> Unit = {
        bearerOperation(
            "getRecommendedDidCredentials",
            ApiTags.XRPC,
            "Get recommended DID credentials",
            """
            `com.atproto.identity.getRecommendedDidCredentials`. Returns the rotation keys,
            `alsoKnownAs` handle URI, verification method, and PDS service endpoint recommended for
            updating the account's PLC document to point at this server.
            """,
        )
        response {
            ok(
                "Recommended DID document credentials for the account.",
                RecommendedDidCredentialsResponse(
                    rotationKeys = listOf("did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
                    alsoKnownAs = listOf("at://${DocExamples.HANDLE}"),
                    verificationMethods = mapOf("atproto" to "did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
                    services = mapOf("atproto_pds" to examplePlcService),
                ),
            )
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val requestPlcOperationSignature: RouteConfig.() -> Unit = {
        bearerOperation(
            "requestPlcOperationSignature",
            ApiTags.XRPC,
            "Request a PLC operation confirmation token",
            """
            `com.atproto.identity.requestPlcOperationSignature`. Issues a short-lived single-use
            confirmation token required before calling `signPlcOperation` without a fresh passkey
            step-up assertion.
            """,
        )
        response {
            ok("A confirmation token was issued.", EmptyPdsResponse())
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            authRequired()
            pdsError(HttpStatusCode.Forbidden, migrationForbidden)
            notConfigured()
        }
    }

    val signPlcOperation: RouteConfig.() -> Unit = {
        bearerOperation(
            "signPlcOperation",
            ApiTags.XRPC,
            "Sign a PLC operation",
            """
            `com.atproto.identity.signPlcOperation`. Signs a PLC update chained to the account's
            latest operation after verifying either a single-use confirmation token or a fresh
            passkey step-up assertion.
            """,
        )
        request {
            jsonBody(
                SignPlcOperationRequest(
                    token = "plc-confirm-token",
                    rotationKeys = listOf("did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
                    alsoKnownAs = listOf("at://${DocExamples.HANDLE}"),
                    verificationMethods = mapOf("atproto" to "did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"),
                    services = mapOf("atproto_pds" to examplePlcService),
                ),
                "Confirmation proof and optional PLC fields to replace on the next operation.",
            )
        }
        response {
            ok("The signed PLC operation.", SignPlcOperationResponse(operation = examplePlcOperation))
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            pdsError(HttpStatusCode.Conflict, migrationInvalidRequest)
            authRequired()
            pdsError(
                HttpStatusCode.Forbidden,
                migrationForbidden,
                ErrorCase("InvalidToken", "The confirmation token or passkey step-up assertion was rejected.", "Invalid token"),
            )
            notConfigured()
        }
    }

    val submitPlcOperation: RouteConfig.() -> Unit = {
        bearerOperation(
            "submitPlcOperation",
            ApiTags.XRPC,
            "Submit a signed PLC operation",
            """
            `com.atproto.identity.submitPlcOperation`. Validates the signature and chain linkage of
            a signed `plc_operation` against authorized rotation keys and submits it to the
            configured PLC directory.
            """,
        )
        request {
            jsonBody(
                SubmitPlcOperationRequest(operation = examplePlcOperation),
                "A signed `plc_operation` chained to the current PLC head or a valid genesis operation.",
            )
        }
        response {
            ok("The PLC directory accepted the operation.", EmptyPdsResponse())
            pdsError(HttpStatusCode.BadRequest, migrationInvalidRequest)
            pdsError(HttpStatusCode.Conflict, migrationInvalidRequest)
            authRequired()
            pdsError(
                HttpStatusCode.Forbidden,
                migrationForbidden,
                ErrorCase("InvalidSignature", "The operation signature failed verification.", "Invalid signature"),
            )
            notConfigured()
        }
    }
}
