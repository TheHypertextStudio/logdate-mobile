package app.logdate.server.routes.docs

import app.logdate.server.atproto.migration.BlueskyMigrationCompleteData
import app.logdate.server.atproto.migration.BlueskyMigrationCompleteRequest
import app.logdate.server.atproto.migration.BlueskyMigrationCompleteResponse
import app.logdate.server.atproto.migration.BlueskyMigrationInspectData
import app.logdate.server.atproto.migration.BlueskyMigrationInspectRequest
import app.logdate.server.atproto.migration.BlueskyMigrationInspectResponse
import app.logdate.server.atproto.migration.BlueskyMigrationMode
import app.logdate.server.atproto.migration.BlueskyMigrationPhase
import app.logdate.server.atproto.migration.BlueskyMigrationStageData
import app.logdate.server.atproto.migration.BlueskyMigrationStageRequest
import app.logdate.server.atproto.migration.BlueskyMigrationStageResponse
import app.logdate.server.atproto.migration.BlueskyMigrationStatusData
import app.logdate.server.atproto.migration.BlueskyMigrationStatusResponse
import app.logdate.server.atproto.migration.PlannedDidCredentials
import app.logdate.server.openapi.ApiTags
import app.logdate.server.routes.ErrorCase
import app.logdate.server.routes.ErrorEnvelope
import app.logdate.server.routes.apiError
import app.logdate.server.routes.bearerOperation
import app.logdate.server.routes.bearerUnauthorized
import app.logdate.server.routes.jsonBody
import app.logdate.server.routes.ok
import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.smiley4.ktoropenapi.config.ResponsesConfig
import io.github.smiley4.ktoropenapi.config.RouteConfig
import io.ktor.http.HttpStatusCode
import studio.hypertext.atproto.plc.PlcService

internal object BlueskyMigrationDocs {
    private const val MIGRATION_ID = "01948c7a-6f2a-7b31-a8d0-0a42c191a001"
    private const val SAMPLE_DID = "did:plc:abcdefghijklmnopqrstuvwx"
    private const val SAMPLE_HANDLE = "alice.bsky.social"
    private const val SAMPLE_PDS = "https://bsky.social"
    private const val SAMPLE_KEY = "did:key:zQ3shokFTS3brHcDQrn82RUDfCZESWL1ZdCEJwekUDPQiYBme"
    private const val SAMPLE_UPDATED_AT = "2026-12-29T19:15:00Z"

    private val exampleCredentials =
        PlannedDidCredentials(
            rotationKeys = listOf(SAMPLE_KEY),
            alsoKnownAs = listOf("at://$SAMPLE_HANDLE"),
            verificationMethods = mapOf("atproto" to SAMPLE_KEY),
            services = mapOf("atproto_pds" to PlcService(type = "AtprotoPersonalDataServer", endpoint = "https://logdate.app")),
        )

    private val exampleStatus =
        BlueskyMigrationStatusResponse(
            data =
                BlueskyMigrationStatusData(
                    migrationId = MIGRATION_ID,
                    did = SAMPLE_DID,
                    handle = SAMPLE_HANDLE,
                    sourcePdsUrl = SAMPLE_PDS,
                    mode = BlueskyMigrationMode.IDENTITY_ONLY,
                    phase = BlueskyMigrationPhase.INSPECTED,
                    estimatedRepoBytes = 2_048_000L,
                    blobCount = 12,
                    importedRecords = 0,
                    importedBlobs = 0,
                    reservedSigningKey = null,
                    updatedAt = SAMPLE_UPDATED_AT,
                ),
        )

    val inspect: RouteConfig.() -> Unit = {
        bearerOperation(
            "inspectAtprotoMigration",
            ApiTags.IDENTITY,
            "Inspect an AT Protocol account for migration",
            """
            Migrate an existing Atmosphere account from Bluesky, photo-sharing apps, or any AT
            Protocol PDS onto LogDate. Opens a transient session on the source PDS to verify DID
            ownership, inspect the current PLC document, estimate repository size, and count blobs.
            Source passwords are never saved or logged, and `identity_only` is recommended by
            default.
            """,
        )
        request {
            jsonBody(
                BlueskyMigrationInspectRequest(
                    handle = SAMPLE_HANDLE,
                    sourcePdsUrl = SAMPLE_PDS,
                    identifier = SAMPLE_HANDLE,
                    password = "app-password-example",
                ),
                "AT Protocol handle, optional source PDS origin, optional alternate login identifier, and transient credentials.",
            )
        }
        response {
            ok(
                "Inspection summary and ephemeral migration session ID.",
                BlueskyMigrationInspectResponse(
                    data =
                        BlueskyMigrationInspectData(
                            migrationId = MIGRATION_ID,
                            did = SAMPLE_DID,
                            handle = SAMPLE_HANDLE,
                            sourcePdsUrl = SAMPLE_PDS,
                            recommendedMode = BlueskyMigrationMode.IDENTITY_ONLY,
                            maxRepoBytes = 52_428_800L,
                            estimatedRepoBytes = 2_048_000L,
                            blobCount = 12,
                            repoActive = true,
                            repoRev = "3m4k2abcdef",
                            currentRotationKeys = listOf(SAMPLE_KEY),
                            currentPdsEndpoint = SAMPLE_PDS,
                            phase = BlueskyMigrationPhase.INSPECTED,
                        ),
                ),
            )
            migrationErrors()
            apiError(
                HttpStatusCode.BadRequest,
                ErrorCase("MIGRATION_INVALID_REQUEST", "The handle or source PDS URL is invalid.", "Enter a valid AT Protocol handle"),
            )
            apiError(
                HttpStatusCode.BadGateway,
                ErrorCase("MIGRATION_UPSTREAM_FAILED", "The source PDS or DID lookup failed.", "Could not resolve DID"),
            )
        }
    }

    val stage: RouteConfig.() -> Unit = {
        bearerOperation(
            "stageAtprotoMigration",
            ApiTags.IDENTITY,
            "Stage an AT Protocol account migration",
            """
            Reserves a LogDate signing key, prepares the PLC update with the owner's recovery key
            first, optionally imports repository records and blobs when `full_repo` fits within the
            configured byte cap, requests the source PDS email token, and returns passkey step-up
            options.
            """,
        )
        request {
            jsonBody(
                BlueskyMigrationStageRequest(
                    migrationId = MIGRATION_ID,
                    mode = BlueskyMigrationMode.IDENTITY_ONLY,
                ),
                "Migration session ID and chosen transfer mode (`identity_only` by default).",
            )
        }
        response {
            ok(
                "Staging summary, planned PLC credentials, and LogDate passkey challenge.",
                BlueskyMigrationStageResponse(
                    data =
                        BlueskyMigrationStageData(
                            migrationId = MIGRATION_ID,
                            did = SAMPLE_DID,
                            handle = SAMPLE_HANDLE,
                            mode = BlueskyMigrationMode.IDENTITY_ONLY,
                            phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
                            reservedSigningKey = SAMPLE_KEY,
                            importedRecords = 0,
                            importedBlobs = 0,
                            plcTokenRequested = true,
                            plannedCredentials = exampleCredentials,
                            passkey = PasskeyAuthenticationOptions("challenge", "logdate.app"),
                        ),
                ),
            )
            migrationErrors()
            apiError(
                HttpStatusCode.NotFound,
                ErrorCase("MIGRATION_NOT_FOUND", "The migration session does not exist or expired.", "Migration session was not found"),
            )
            apiError(
                HttpStatusCode.PayloadTooLarge,
                ErrorCase("MIGRATION_QUOTA_EXCEEDED", "The repository exceeds the migration byte cap.", "Source repository exceeds limit"),
            )
            apiError(
                HttpStatusCode.BadGateway,
                ErrorCase("MIGRATION_UPSTREAM_FAILED", "The source PDS rejected the staging step.", "Source PDS error"),
            )
        }
    }

    val complete: RouteConfig.() -> Unit = {
        bearerOperation(
            "completeAtprotoMigration",
            ApiTags.IDENTITY,
            "Complete an AT Protocol account migration",
            """
            Verifies the fresh LogDate passkey assertion, asks the source PDS to sign the PLC
            operation with the email confirmation token, submits and reads back the updated DID
            document, updates the LogDate account, activates the LogDate PDS, and deactivates the
            previous server on a best-effort basis.
            """,
        )
        request {
            jsonBody(
                BlueskyMigrationCompleteRequest(
                    migrationId = MIGRATION_ID,
                    plcToken = "EMAIL-PLC-TOKEN",
                    challenge = "challenge",
                    credential =
                        PasskeyAuthenticationResponse(
                            id = "cred-id",
                            rawId = "cred-id",
                            response = AuthenticatorAssertionResponse("data", "data", "signature", null),
                        ),
                ),
                "Migration session ID, source PLC email token, and fresh LogDate passkey assertion.",
            )
        }
        response {
            ok(
                "Final migration outcome and source deactivation status.",
                BlueskyMigrationCompleteResponse(
                    data =
                        BlueskyMigrationCompleteData(
                            migrationId = MIGRATION_ID,
                            did = SAMPLE_DID,
                            handle = SAMPLE_HANDLE,
                            mode = BlueskyMigrationMode.IDENTITY_ONLY,
                            phase = BlueskyMigrationPhase.COMPLETE,
                            logdatePdsActivated = true,
                            sourceDeactivated = true,
                            sourceDeactivationNote = null,
                            rotationKeys = listOf(SAMPLE_KEY),
                            importedRecords = 0,
                            importedBlobs = 0,
                        ),
                ),
            )
            migrationErrors()
            apiError(
                HttpStatusCode.NotFound,
                ErrorCase("MIGRATION_NOT_FOUND", "The migration session does not exist or expired.", "Migration session was not found"),
            )
            apiError(
                HttpStatusCode.BadGateway,
                ErrorCase("MIGRATION_UPSTREAM_FAILED", "The PLC directory or source PDS failed.", "PLC update failed"),
            )
        }
    }

    val status: RouteConfig.() -> Unit = {
        bearerOperation(
            "getAtprotoMigrationStatus",
            ApiTags.IDENTITY,
            "Get AT Protocol migration status",
            """
            Returns the live phase and progress counters for the account's latest migration session,
            or for the session selected by the optional `migrationId` query parameter.
            """,
        )
        request {
            queryParameter<String>("migrationId") {
                description = "Optional migration session ID returned by inspect."
                required = false
            }
        }
        response {
            ok("Current phase and summary for the migration session.", exampleStatus)
            migrationErrors()
            apiError(
                HttpStatusCode.NotFound,
                ErrorCase("MIGRATION_NOT_FOUND", "No active migration session matches.", "Migration session was not found"),
            )
        }
    }

    val statusById: RouteConfig.() -> Unit = {
        bearerOperation(
            "getAtprotoMigrationStatusById",
            ApiTags.IDENTITY,
            "Get migration status by ID",
            """
            Returns the live phase and progress counters for the specified migration session owned by
            the signed-in account.
            """,
        )
        request {
            pathParameter<String>("migrationId") {
                description = "The migration session identifier returned by inspect."
                required = true
            }
        }
        response {
            ok("Current phase and summary for the migration session.", exampleStatus)
            migrationErrors()
            apiError(
                HttpStatusCode.NotFound,
                ErrorCase("MIGRATION_NOT_FOUND", "No active migration session matches.", "Migration session was not found"),
            )
        }
    }

    private fun ResponsesConfig.migrationErrors() {
        bearerUnauthorized(ErrorEnvelope.API)
        apiError(
            HttpStatusCode.Forbidden,
            ErrorCase(
                "MIGRATION_UNAVAILABLE",
                "The account does not have beta access, or confirmation failed.",
                "AT Protocol account migration is not enabled for this account.",
            ),
        )
        apiError(
            HttpStatusCode.Conflict,
            ErrorCase("MIGRATION_CONFLICT", "The account or migration phase cannot proceed.", "Migration conflict"),
        )
        apiError(
            HttpStatusCode.NotImplemented,
            ErrorCase(
                "MIGRATION_UNAVAILABLE",
                "AT Protocol account migration is disabled on this server.",
                "AT Protocol account migration is unavailable on this server.",
            ),
        )
    }
}
