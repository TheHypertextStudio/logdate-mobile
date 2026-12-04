package app.logdate.server.logdate

import app.logdate.server.identity.adoption.IdentityWriteExpectation
import studio.hypertext.atproto.identity.AtprotoDid
import java.util.UUID

/**
 * What an upload writes. [BACKUP_PART] is one staged part of a backup sent in parts: it is never
 * attached to a record, and its object is deleted once the backup completes, is abandoned or expires.
 */
internal enum class ObjectUploadKind { HOSTED_REPO, MEDIA, BACKUP, SPACE, BACKUP_PART }

internal data class ObjectUpload(
    val id: String,
    val origin: IdentityWriteExpectation,
    val repo: AtprotoDid?,
    val path: String,
    val kind: ObjectUploadKind = ObjectUploadKind.HOSTED_REPO,
    val space: String? = null,
    val legacyMigrationId: String? = null,
    val legacyMigrationVersion: Long? = null,
)

/** No provider work takes place inside these short admission/finalization transactions. */
internal interface ObjectUploads {
    suspend fun begin(
        origin: IdentityWriteExpectation,
        repo: AtprotoDid?,
        path: String,
        kind: ObjectUploadKind = ObjectUploadKind.HOSTED_REPO,
        space: String? = null,
    ): ObjectUpload

    suspend fun beginMigration(
        origin: IdentityWriteExpectation,
        path: String,
        space: String,
        migrationId: String,
        migrationVersion: Long,
    ): ObjectUpload = begin(origin, null, path, ObjectUploadKind.SPACE, space)

    suspend fun stored(upload: ObjectUpload)

    suspend fun <T> attach(
        upload: ObjectUpload,
        publish: () -> T,
        ownsResult: (T) -> Boolean = { true },
    ): T

    suspend fun cleanup(
        upload: ObjectUpload,
        deleteObject: (String) -> Boolean,
    ): Boolean = false

    suspend fun pendingCleanup(after: String? = null): List<ObjectUpload> = emptyList()

    /**
     * Opens the ticket for writing the backup part at [path], or reopens the earlier ticket when the
     * part is sent again under the same identity. The caller marks it [stored] once the write ends,
     * whether or not it succeeded, because a part's object is only ever deleted.
     */
    suspend fun stagePart(
        origin: IdentityWriteExpectation,
        path: String,
    ): ObjectUpload = ObjectUpload("", origin, null, path, ObjectUploadKind.BACKUP_PART)

    /** The ticket of the backup part [owner] staged at [path], or null when none was recorded. */
    suspend fun stagedPart(
        owner: UUID,
        path: String,
    ): ObjectUpload? = null

    /** Recovery rechecks the settled-write grace under the owner lock. */
    suspend fun recover(
        upload: ObjectUpload,
        deleteObject: (String) -> Boolean,
    ): Boolean = false

    /** Non-database servers do not advertise durable adoption. */
    object Direct : ObjectUploads {
        override suspend fun begin(
            origin: IdentityWriteExpectation,
            repo: AtprotoDid?,
            path: String,
            kind: ObjectUploadKind,
            space: String?,
        ) = ObjectUpload("", origin, repo, path, kind, space)

        override suspend fun stored(upload: ObjectUpload) = Unit

        override suspend fun <T> attach(
            upload: ObjectUpload,
            publish: () -> T,
            ownsResult: (T) -> Boolean,
        ): T = publish()
    }
}
