package app.logdate.server.openapi.schemadocs

import app.logdate.server.openapi.SchemaDoc

/** Prose for the AT Protocol PDS migration and PLC signing XRPC schemas. */
internal object AtProtoMigrationSchemaDocs {
    val docs: Map<String, SchemaDoc> =
        mapOf(
            "MissingBlobRecord" to
                SchemaDoc(
                    "A blob referenced by the account repository that has not been uploaded yet.",
                    mapOf(
                        "cid" to "The missing blob's CID.",
                        "recordUri" to "AT URI of a record referencing this blob.",
                    ),
                ),
            "ListMissingBlobsResponse" to
                SchemaDoc(
                    "One page of missing blobs referenced by the account repository.",
                    mapOf(
                        "cursor" to "CID cursor to pass to the next page, or `null` when complete.",
                        "blobs" to "Missing blobs on this page.",
                    ),
                ),
            "DeactivateAccountRequest" to
                SchemaDoc(
                    "Optional scheduling metadata when deactivating a hosted account during migration.",
                    mapOf("deleteAfter" to "Optional ISO-8601 timestamp after which deactivated data may be deleted."),
                ),
            "CheckAccountStatusResponse" to
                SchemaDoc(
                    "Account activation and repository import progress.",
                    mapOf(
                        "activated" to "Whether the account is currently active on this PDS.",
                        "validDid" to "Whether the account has a valid AT Protocol DID.",
                        "repoCommit" to "Current head commit CID, or empty before any commit.",
                        "repoRev" to "Current repository revision TID, or empty before any commit.",
                        "repoBlocks" to "Number of blocks stored in the repository.",
                        "indexedRecords" to "Number of records indexed in the MST.",
                        "privateStateValues" to "Count of private state values stored (always `0` on this endpoint).",
                        "expectedBlobs" to "Number of unique blobs referenced by imported records.",
                        "importedBlobs" to "Number of referenced blobs already present in blob storage.",
                    ),
                ),
            "ReserveSigningKeyRequest" to
                SchemaDoc(
                    "Optional DID verification when reserving a signing key.",
                    mapOf("did" to "Optional DID being imported; if present it must match the authenticated account."),
                ),
            "ReserveSigningKeyResponse" to
                SchemaDoc(
                    "Reserved signing key for DID credentials.",
                    mapOf("signingKey" to "The account's active signing key encoded as a `did:key`."),
                ),
            "RecommendedDidCredentialsResponse" to
                SchemaDoc(
                    "Recommended DID document fields for pointing an identity at this server.",
                    mapOf(
                        "rotationKeys" to "Recommended rotation keys as `did:key` strings.",
                        "alsoKnownAs" to "Recommended `at://` handle URIs.",
                        "verificationMethods" to "Map of verification method names to `did:key` strings.",
                        "services" to "Map of service names (including `atproto_pds`) to service endpoints.",
                    ),
                ),
            "PlcService" to
                SchemaDoc(
                    "A service entry inside a PLC operation or DID document.",
                    mapOf(
                        "type" to "Service type (for example `AtprotoPersonalDataServer`).",
                        "endpoint" to "HTTPS base URL for the service.",
                    ),
                ),
            "PlcOperation" to
                SchemaDoc(
                    "A signed or unsigned PLC directory operation.",
                    mapOf(
                        "type" to "Operation type (`plc_operation`).",
                        "prev" to "CID of the previous PLC operation, or `null` for a genesis operation.",
                        "rotationKeys" to "Authorized rotation keys as `did:key` strings.",
                        "verificationMethods" to "Map of verification method IDs to `did:key` strings.",
                        "alsoKnownAs" to "List of `at://` handle URIs.",
                        "services" to "Map of service IDs to service entries.",
                        "sig" to "Base64url-encoded signature over the unsigned operation, or `null` if unsigned.",
                    ),
                ),
            "SignPlcOperationRequest" to
                SchemaDoc(
                    "Confirmation proof and optional PLC fields to sign.",
                    mapOf(
                        "token" to "Single-use confirmation token from `requestPlcOperationSignature`, if not using passkey step-up.",
                        "passkeyChallenge" to "Challenge for a fresh passkey step-up assertion.",
                        "passkeyCredential" to "Signed passkey assertion proving recent user verification.",
                        "rotationKeys" to "Optional replacement rotation keys.",
                        "alsoKnownAs" to "Optional replacement `at://` handle URIs.",
                        "verificationMethods" to "Optional replacement verification methods.",
                        "services" to "Optional replacement service map.",
                    ),
                ),
            "SignPlcOperationResponse" to
                SchemaDoc(
                    "Result of signing a PLC update operation.",
                    mapOf("operation" to "The signed `plc_operation` ready for submission."),
                ),
            "SubmitPlcOperationRequest" to
                SchemaDoc(
                    "Signed PLC operation to submit to the directory.",
                    mapOf("operation" to "The signed `plc_operation` chained to the current PLC head."),
                ),
        )
}
