package app.logdate.server.openapi.schemadocs

import app.logdate.server.openapi.SchemaDoc

/** Prose for the guided Atmosphere PDS-to-LogDate account migration API schemas. */
internal object BlueskyMigrationSchemaDocs {
    val docs: Map<String, SchemaDoc> =
        mapOf(
            "BlueskyMigrationMode" to
                SchemaDoc(
                    "Whether migration moves only the DID/handle or also copies repository records and blobs.",
                    enumValues =
                        mapOf(
                            "identity_only" to "Move the DID and handle without copying the source PDS repository records or blobs.",
                            "full_repo" to "Also import repository records and referenced blobs up to the configured byte limit.",
                        ),
                ),
            "BlueskyMigrationPhase" to
                SchemaDoc(
                    "Current step of a guided Atmosphere PDS-to-LogDate migration session.",
                    enumValues =
                        mapOf(
                            "inspected" to "Source identity and repository metadata were verified.",
                            "staging" to "LogDate is reserving the signing key and preparing the PLC update.",
                            "awaiting_confirmation" to "Ready for the source PLC email token and fresh LogDate passkey confirmation.",
                            "updating_directory" to "Submitting and verifying the signed PLC operation.",
                            "activating" to "Updating the LogDate account identity and activating the hosted PDS.",
                            "complete" to "Migration finished and the account is active on LogDate.",
                            "failed" to "Migration stopped before completing; inspect failureReason for details.",
                        ),
                ),
            "PlannedDidCredentials" to
                SchemaDoc(
                    "DID credentials prepared for the PLC update pointing at LogDate.",
                    mapOf(
                        "rotationKeys" to "Authorized rotation keys with the owner's LogDate recovery key first.",
                        "alsoKnownAs" to "Verified `at://` handle URIs kept on the identity.",
                        "verificationMethods" to "Map of verification method IDs to `did:key` strings.",
                        "services" to "Map of service IDs (including `atproto_pds`) to endpoints.",
                    ),
                ),
            "BlueskyMigrationInspectRequest" to
                SchemaDoc(
                    "Transient credentials used to inspect an existing Atmosphere account before migration.",
                    mapOf(
                        "handle" to "The AT Protocol handle being migrated.",
                        "sourcePdsUrl" to "Optional HTTPS origin of the source PDS; inferred from the DID document when omitted.",
                        "identifier" to "Optional source PDS login identifier; defaults to the normalized handle when omitted or blank.",
                        "password" to "Source PDS password or app password; never persisted or logged.",
                    ),
                ),
            "BlueskyMigrationInspectData" to
                SchemaDoc(
                    "Summary returned after inspecting a source AT Protocol account.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier owned by this account.",
                        "did" to "Resolved DID of the source account.",
                        "handle" to "Verified handle of the source account.",
                        "sourcePdsUrl" to "Validated HTTPS origin of the source PDS.",
                        "recommendedMode" to "Default recommended mode (`identity_only`).",
                        "maxRepoBytes" to "Server byte limit applied to optional `full_repo` imports.",
                        "estimatedRepoBytes" to "Estimated repository size reported by the source PDS, when available.",
                        "blobCount" to "Number of blobs listed by the source PDS.",
                        "repoActive" to "Whether the source repository is currently active.",
                        "repoRev" to "Latest repository revision TID from the source PDS, when available.",
                        "currentRotationKeys" to "Rotation keys currently published in the PLC directory.",
                        "currentPdsEndpoint" to "Current `atproto_pds` endpoint from the DID document, when present.",
                        "phase" to "Current migration session phase.",
                    ),
                ),
            "BlueskyMigrationInspectResponse" to
                SchemaDoc(
                    "Response envelope for inspecting an AT Protocol account.",
                    mapOf(
                        "success" to "Whether the request succeeded.",
                        "data" to "Inspection summary and migration session identifier.",
                    ),
                ),
            "BlueskyMigrationStageRequest" to
                SchemaDoc(
                    "Request to stage a previously inspected AT Protocol account migration.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier returned by inspect.",
                        "mode" to "Transfer mode (`identity_only` by default).",
                    ),
                ),
            "BlueskyMigrationStageData" to
                SchemaDoc(
                    "Staging summary, planned PLC credentials, and LogDate passkey challenge.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier.",
                        "did" to "DID being migrated.",
                        "handle" to "Handle being preserved.",
                        "mode" to "Selected migration mode.",
                        "phase" to "Current migration session phase.",
                        "reservedSigningKey" to "LogDate signing key reserved for the migrated identity.",
                        "importedRecords" to "Count of repository records imported during staging.",
                        "importedBlobs" to "Count of referenced blobs imported during staging.",
                        "importedCollectionCounts" to "Per-collection count of records imported during staging, empty for `identity_only`.",
                        "plcTokenRequested" to "Whether the source PDS email confirmation token was requested.",
                        "plannedCredentials" to "DID credentials prepared for the PLC update.",
                        "passkey" to "WebAuthn passkey step-up options for confirming completion on LogDate.",
                    ),
                ),
            "BlueskyMigrationStageResponse" to
                SchemaDoc(
                    "Response envelope for staging an AT Protocol account migration.",
                    mapOf(
                        "success" to "Whether the request succeeded.",
                        "data" to "Staging outcome and confirmation challenge.",
                    ),
                ),
            "BlueskyMigrationCompleteRequest" to
                SchemaDoc(
                    "Confirmation tokens required to complete a staged AT Protocol account migration.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier.",
                        "plcToken" to "One-time PLC confirmation token sent by the source PDS; never persisted or logged.",
                        "challenge" to "WebAuthn step-up challenge returned during staging.",
                        "credential" to "Fresh LogDate passkey assertion answering the challenge.",
                    ),
                ),
            "BlueskyMigrationCompleteData" to
                SchemaDoc(
                    "Final outcome after PLC cutover and LogDate PDS activation.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier.",
                        "did" to "Migrated DID.",
                        "handle" to "Migrated handle.",
                        "mode" to "Migration mode that completed.",
                        "phase" to "Final migration phase (`complete`).",
                        "logdatePdsActivated" to "Whether the account's LogDate PDS state is now active.",
                        "sourceDeactivated" to "Whether the previous PDS was deactivated automatically.",
                        "sourceDeactivationNote" to "User-facing note when best-effort source deactivation failed.",
                        "rotationKeys" to "Final rotation keys written in the PLC update.",
                        "importedRecords" to "Total repository records imported.",
                        "importedBlobs" to "Total blobs imported.",
                        "importedCollectionCounts" to "Per-collection count of records imported, empty for `identity_only`.",
                    ),
                ),
            "BlueskyMigrationCompleteResponse" to
                SchemaDoc(
                    "Response envelope for completing an AT Protocol account migration.",
                    mapOf(
                        "success" to "Whether the request succeeded.",
                        "data" to "Final migration outcome.",
                    ),
                ),
            "BlueskyMigrationStatusData" to
                SchemaDoc(
                    "Live phase and summary counters for an AT Protocol account migration session.",
                    mapOf(
                        "migrationId" to "Ephemeral migration session identifier.",
                        "did" to "DID associated with the migration.",
                        "handle" to "Handle associated with the migration.",
                        "sourcePdsUrl" to "Validated HTTPS origin of the source PDS.",
                        "mode" to "Selected migration mode.",
                        "phase" to "Current migration phase.",
                        "estimatedRepoBytes" to "Estimated repository size from inspection, when available.",
                        "blobCount" to "Number of blobs reported during inspection.",
                        "importedRecords" to "Repository records imported so far.",
                        "importedBlobs" to "Blobs imported so far.",
                        "importedCollectionCounts" to "Per-collection count of records imported so far, empty for `identity_only`.",
                        "reservedSigningKey" to "Reserved LogDate signing key once staged.",
                        "sourceDeactivated" to "Whether the source PDS was deactivated after cutover.",
                        "sourceDeactivationNote" to "Note when source deactivation could not finish automatically.",
                        "failureReason" to "Failure summary when the migration phase is `failed`.",
                        "updatedAt" to "ISO-8601 timestamp when this session last updated.",
                    ),
                ),
            "BlueskyMigrationStatusResponse" to
                SchemaDoc(
                    "Response envelope for reading AT Protocol account migration status.",
                    mapOf(
                        "success" to "Whether the request succeeded.",
                        "data" to "Current migration status snapshot.",
                    ),
                ),
        )
}
