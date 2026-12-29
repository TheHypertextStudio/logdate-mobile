package app.logdate.server.openapi.schemadocs

import app.logdate.server.openapi.SchemaDoc

private const val COM_SPACE_FIELD =
    "Personal space URI (`at:space/{did}/app.logdate.space.personal/self` or legacy `at://{did}/space/...`)."
private const val COM_AUTHORITY_FIELD = "DID that owns the personal space."
private const val COM_SEQ_FIELD = "Monotonic sequence number of this space change."
private const val COM_RKEY_FIELD = "Sealed record key."

/** Prose for the `com.atproto.space.*` request and response schemas. */
internal object ComAtprotoSpaceSchemaDocs {
    val docs: Map<String, SchemaDoc> =
        mapOf(
            "CreateSpaceInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.createSpace`.",
                    mapOf(
                        "type" to "Space type; only `app.logdate.space.personal` is accepted.",
                        "skey" to "Space key; defaults to `self`.",
                        "space" to COM_SPACE_FIELD,
                    ),
                ),
            "SpaceDescriptorOutput" to
                SchemaDoc(
                    "Metadata describing the owner's personal space.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "uri" to "Canonical `at:space/...` URI for the space.",
                        "authority" to COM_AUTHORITY_FIELD,
                        "type" to "Space type (`app.logdate.space.personal`).",
                        "skey" to "Space key (`self`).",
                        "seq" to "Latest sequence number in the space.",
                    ),
                ),
            "SpaceCreateRecordInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.createRecord`.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "collection" to "Record collection (`app.logdate.crypto.sealed`).",
                        "rkey" to COM_RKEY_FIELD,
                        "record" to "Sealed envelope JSON payload.",
                        "blobs" to "CIDs of space blobs referenced by the record (at most 64).",
                        "validate" to "Optional ATProto validation flag retained for compatibility.",
                    ),
                ),
            "SpaceCreateRecordOutput" to
                SchemaDoc(
                    "Result of `com.atproto.space.createRecord`.",
                    mapOf(
                        "uri" to "Canonical URI of the created sealed record.",
                        "cid" to "CID of the stored record.",
                        "seq" to COM_SEQ_FIELD,
                    ),
                ),
            "SpaceApplyWriteItem" to
                SchemaDoc(
                    "One create, update, or delete operation in `com.atproto.space.applyWrites`.",
                    mapOf(
                        "\$type" to "Operation variant (`#create`, `#update`, or `#delete`).",
                        "collection" to "Record collection (`app.logdate.crypto.sealed`).",
                        "rkey" to COM_RKEY_FIELD,
                        "value" to "Sealed envelope payload for create or update operations.",
                        "blobs" to "CIDs of space blobs referenced by the record.",
                        "swapRecord" to "Expected current CID for optimistic concurrency.",
                    ),
                ),
            "SpaceApplyWritesInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.applyWrites`.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "writes" to "Ordered list of 1 to 200 record operations.",
                        "validate" to "Optional ATProto validation flag retained for compatibility.",
                    ),
                ),
            "SpaceApplyWriteResultOutput" to
                SchemaDoc(
                    "Outcome of one write inside `com.atproto.space.applyWrites`.",
                    mapOf(
                        "\$type" to "Result variant (`#createResult`, `#updateResult`, or `#deleteResult`).",
                        "uri" to "Record URI for create or update results.",
                        "cid" to "Stored record CID for create or update results.",
                        "seq" to COM_SEQ_FIELD,
                    ),
                ),
            "SpaceApplyWritesOutput" to
                SchemaDoc(
                    "Result of `com.atproto.space.applyWrites`.",
                    mapOf(
                        "results" to "Per-operation results matching the request order.",
                        "seq" to "Sequence number of the last applied operation.",
                    ),
                ),
            "SpaceClearRecordsInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.clearRecords`.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "collection" to "Optional collection filter (`app.logdate.crypto.sealed`).",
                    ),
                ),
            "SpaceClearRecordsOutput" to
                SchemaDoc(
                    "Result of `com.atproto.space.clearRecords`.",
                    mapOf(
                        "deletedCount" to "Number of live records deleted.",
                        "seq" to "Latest sequence number after clearing.",
                    ),
                ),
            "AuthorizeSpaceSyncInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.authorizeSpaceSync`.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "audience" to "Optional audience DID requested for sync.",
                        "scope" to "Optional scope string requested for sync.",
                    ),
                ),
            "AuthorizeSpaceSyncOutput" to
                SchemaDoc(
                    "Short-lived sync authorization for a personal space.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "authority" to COM_AUTHORITY_FIELD,
                        "authorized" to "True when sync is authorized.",
                        "authorizationId" to "Unique identifier for this sync authorization.",
                        "cursor" to "Latest sequence number at authorization time.",
                        "expiresAt" to "ISO-8601 expiration time.",
                        "maxChangesLimit" to "Maximum changes returned per listing page.",
                    ),
                ),
            "ConfirmRegistrationInput" to
                SchemaDoc(
                    "Body of `com.atproto.space.confirmRegistration`.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "registrationId" to "Optional client registration identifier.",
                        "handle" to "Optional handle associated with the registration.",
                    ),
                ),
            "ConfirmRegistrationOutput" to
                SchemaDoc(
                    "Confirmation that a personal space is registered on this server.",
                    mapOf(
                        "space" to COM_SPACE_FIELD,
                        "authority" to COM_AUTHORITY_FIELD,
                        "registered" to "True when registration is confirmed.",
                        "confirmedAt" to "ISO-8601 confirmation timestamp.",
                        "cursor" to "Latest sequence number in the space.",
                    ),
                ),
            "SpaceGetRecordOutput" to
                SchemaDoc(
                    "One sealed record fetched via `com.atproto.space.getRecord`.",
                    mapOf(
                        "uri" to "Canonical record URI.",
                        "cid" to "Stored record CID.",
                        "seq" to COM_SEQ_FIELD,
                        "value" to "Sealed envelope payload.",
                    ),
                ),
            "SpaceListOpOutput" to
                SchemaDoc(
                    "Latest state of one key in `com.atproto.space.listRecords`.",
                    mapOf(
                        "rkey" to COM_RKEY_FIELD,
                        "seq" to COM_SEQ_FIELD,
                        "deleted" to "True if the key is tombstoned.",
                        "cid" to "Record CID; omitted when deleted.",
                        "value" to "Sealed envelope; omitted when deleted.",
                    ),
                ),
            "SpaceListRecordsOutput" to
                SchemaDoc(
                    "Page of changes returned by `com.atproto.space.listRecords`.",
                    mapOf(
                        "ops" to "Latest state of each key changed after `since`.",
                        "cursor" to "Cursor to pass as `since` for the next page.",
                        "hasMore" to "True when more changes follow this page.",
                    ),
                ),
        )
}
