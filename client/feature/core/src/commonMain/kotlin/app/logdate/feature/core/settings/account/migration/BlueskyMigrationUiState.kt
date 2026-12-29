package app.logdate.feature.core.settings.account.migration

import app.logdate.client.repository.account.BlueskyMigrationCompletion
import app.logdate.client.repository.account.BlueskyMigrationFailure
import app.logdate.client.repository.account.BlueskyMigrationInspection
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.client.repository.account.BlueskyMigrationStageResult
import app.logdate.client.repository.account.BlueskyMigrationStatus

/** High-level step indicator shown on the Step 4 progress view. */
enum class BlueskyMigrationProgressStep(
    val order: Int,
) {
    STAGING(0),
    UPDATING_DIRECTORY(1),
    ACTIVATING(2),
    COMPLETE(3),
}

/** Per-category breakdown rows displayed on the Step 4 outcome screen. */
enum class MovedCategoryKind {
    POSTS,
    PHOTOS_AND_GALLERIES,
    MEDIA_ONLY,
    ARTICLES_AND_WRITING,
    PROFILE_AND_CONNECTIONS,
    OTHER_ATMOSPHERE,
}

/** Exact sub-types present inside a category, derived strictly from reported collection keys. */
enum class MovedCategoryDetail {
    BLUESKY_POSTS,
    COMPATIBLE_FEEDS,
    GALLERIES,
    PHOTOS,
    ARTICLES,
    PROFILE_DETAILS,
    FOLLOWS,
    LIKES,
    REPOSTS,
    CONNECTIONS,
}

data class MovedCategorySummary(
    val kind: MovedCategoryKind,
    val count: Int,
    val details: List<MovedCategoryDetail> = emptyList(),
)

/** Which typed validation or server problem to display without leaking raw JSON or stack traces. */
enum class BlueskyMigrationError {
    FIELDS_REQUIRED,
    INVALID_SOURCE_PDS,
    CODE_REQUIRED,
    UNAVAILABLE,
    NOT_FOUND,
    SOURCE_AUTH_FAILED,
    QUOTA_EXCEEDED,
    CONFIRMATION_FAILED,
    PASSKEY_CANCELLED,
    PASSKEY_UNAVAILABLE,
    PASSKEY_FAILED,
    CONFLICT,
    SIGNED_OUT,
    UNREACHABLE,
    GENERIC,
    ;

    companion object {
        fun from(failure: BlueskyMigrationFailure?): BlueskyMigrationError =
            when (failure) {
                BlueskyMigrationFailure.UNAVAILABLE -> UNAVAILABLE

                BlueskyMigrationFailure.NOT_FOUND -> NOT_FOUND

                BlueskyMigrationFailure.SOURCE_AUTH_FAILED -> SOURCE_AUTH_FAILED

                BlueskyMigrationFailure.QUOTA_EXCEEDED -> QUOTA_EXCEEDED

                BlueskyMigrationFailure.CONFIRMATION_FAILED -> CONFIRMATION_FAILED

                BlueskyMigrationFailure.CONFLICT -> CONFLICT

                BlueskyMigrationFailure.PASSKEY_CANCELLED -> PASSKEY_CANCELLED

                BlueskyMigrationFailure.PASSKEY_UNAVAILABLE -> PASSKEY_UNAVAILABLE

                BlueskyMigrationFailure.PASSKEY_FAILED -> PASSKEY_FAILED

                BlueskyMigrationFailure.SIGNED_OUT -> SIGNED_OUT

                BlueskyMigrationFailure.UNREACHABLE -> UNREACHABLE

                BlueskyMigrationFailure.INVALID_REQUEST,
                BlueskyMigrationFailure.FAILED,
                null,
                -> GENERIC
            }
    }
}

/** State of the guided 4-step Atmosphere account migration flow. */
sealed interface BlueskyMigrationUiState {
    /** Checking server capability and whether an existing migration session is active. */
    data object Checking : BlueskyMigrationUiState

    /** Server flag is off or account lacks beta access. */
    data object Unavailable : BlueskyMigrationUiState

    /** Step 1: Collect handle and password transiently to inspect the current Atmosphere account. */
    data class SignIn(
        val handle: String = "",
        val identifier: String = "",
        val password: String = "",
        val sourcePdsUrl: String = "",
        val showAdvanced: Boolean = false,
        val isSubmitting: Boolean = false,
        val error: BlueskyMigrationError? = null,
    ) : BlueskyMigrationUiState {
        // Never expose transient password contents in logs or diagnostics.
        override fun toString(): String =
            "SignIn(handle=$handle, identifier=$identifier, password=[REDACTED], " +
                "showAdvanced=$showAdvanced, isSubmitting=$isSubmitting, error=$error)"
    }

    /** Step 2: Review inspected account details and choose identity-only vs full repo. */
    data class ReviewMode(
        val inspection: BlueskyMigrationInspection,
        val selectedMode: BlueskyMigrationMode = BlueskyMigrationMode.IDENTITY_ONLY,
        val isStaging: Boolean = false,
        val error: BlueskyMigrationError? = null,
    ) : BlueskyMigrationUiState {
        val sourceHost: String
            get() = formatSourceHost(inspection.currentPdsEndpoint ?: inspection.sourcePdsUrl)

        val isFullRepoOverQuota: Boolean
            get() {
                val estimated = inspection.estimatedRepoBytes ?: return false
                return estimated > inspection.maxRepoBytes
            }

        val quotaFraction: Float
            get() {
                val estimated = inspection.estimatedRepoBytes ?: return 0f
                val limit = inspection.maxRepoBytes
                if (limit <= 0L) return 0f
                return (estimated.toDouble() / limit.toDouble()).toFloat().coerceIn(0f, 1f)
            }
    }

    /** Step 3: Collect email confirmation code and trigger passkey confirmation. */
    data class ConfirmDirectory(
        val staged: BlueskyMigrationStageResult,
        val sourcePdsUrl: String = "",
        val plcToken: String = "",
        val isCompleting: Boolean = false,
        val error: BlueskyMigrationError? = null,
    ) : BlueskyMigrationUiState {
        val sourceHost: String
            get() = formatSourceHost(sourcePdsUrl).ifBlank { "your current server" }

        val destinationHost: String
            get() {
                val endpoint = staged.plannedCredentials.services["atproto_pds"]?.endpoint
                return formatSourceHost(endpoint.orEmpty())
            }

        // Never expose transient PLC confirmation code in logs or diagnostics.
        override fun toString(): String =
            "ConfirmDirectory(migrationId=${staged.migrationId}, mode=${staged.mode}, " +
                "plcToken=[REDACTED], isCompleting=$isCompleting, error=$error)"
    }

    /** Step 4 (in progress): Live progress across staging, directory update, and activation. */
    data class Progress(
        val handle: String,
        val did: String,
        val currentStep: BlueskyMigrationProgressStep,
    ) : BlueskyMigrationUiState

    /** Step 4 (complete or pending deactivation): Honest outcome with per-category breakdown. */
    data class Complete(
        val completion: BlueskyMigrationCompletion,
        val sourcePdsUrl: String = "",
        val isCheckingStatus: Boolean = false,
        val statusCheckNote: String? = null,
    ) : BlueskyMigrationUiState {
        val sourceHost: String
            get() = formatSourceHost(sourcePdsUrl)

        val movedCategories: List<MovedCategorySummary>
            get() =
                summarizeMovedContent(
                    collectionCounts = completion.importedCollectionCounts,
                    importedRecords = completion.importedRecords,
                    importedBlobs = completion.importedBlobs,
                )
    }

    /** Step 4 (existing session waiting on confirmation that needs a fresh passkey challenge). */
    data class NeedsRestart(
        val status: BlueskyMigrationStatus,
    ) : BlueskyMigrationUiState

    /** Step 4 (failed): Honest error with retry/restart options. */
    data class Failed(
        val error: BlueskyMigrationError,
        val canRetryConfirmation: Boolean = false,
        val failedStep: BlueskyMigrationProgressStep = BlueskyMigrationProgressStep.STAGING,
        val failureNote: String? = null,
    ) : BlueskyMigrationUiState
}

/**
 * Groups NSID collection counts and blob counts into plain-language categories without merging
 * unrelated item types, nesting media inside galleries, or claiming absent collection subtypes.
 */
fun summarizeMovedContent(
    collectionCounts: Map<String, Int>,
    importedRecords: Int,
    importedBlobs: Int,
): List<MovedCategorySummary> {
    val totals = mutableMapOf<MovedCategoryKind, Int>()
    val details = mutableMapOf<MovedCategoryKind, MutableSet<MovedCategoryDetail>>()

    collectionCounts.forEach { (nsid, rawCount) ->
        if (rawCount <= 0) return@forEach
        val (kind, detail) = classifyCollection(nsid)
        totals[kind] = (totals[kind] ?: 0) + rawCount
        if (detail != null) {
            details.getOrPut(kind) { linkedSetOf() } += detail
        }
    }

    if (collectionCounts.isEmpty() && importedRecords > 0) {
        totals[MovedCategoryKind.OTHER_ATMOSPHERE] = importedRecords
    }

    return buildList {
        MOVED_CATEGORY_ORDER.forEach { kind ->
            if (kind == MovedCategoryKind.MEDIA_ONLY) {
                if (importedBlobs > 0) add(MovedCategorySummary(kind, count = importedBlobs))
            } else {
                val count = totals[kind] ?: 0
                if (count > 0) {
                    add(MovedCategorySummary(kind, count = count, details = details[kind]?.toList().orEmpty()))
                }
            }
        }
    }
}

private val MOVED_CATEGORY_ORDER =
    listOf(
        MovedCategoryKind.POSTS,
        MovedCategoryKind.PHOTOS_AND_GALLERIES,
        MovedCategoryKind.MEDIA_ONLY,
        MovedCategoryKind.ARTICLES_AND_WRITING,
        MovedCategoryKind.PROFILE_AND_CONNECTIONS,
        MovedCategoryKind.OTHER_ATMOSPHERE,
    )

private fun classifyCollection(nsid: String): Pair<MovedCategoryKind, MovedCategoryDetail?> =
    when {
        nsid == "app.bsky.feed.post" -> {
            MovedCategoryKind.POSTS to MovedCategoryDetail.BLUESKY_POSTS
        }

        nsid.startsWith("blue.flashes.") -> {
            MovedCategoryKind.POSTS to MovedCategoryDetail.COMPATIBLE_FEEDS
        }

        nsid.startsWith("social.grain.") -> {
            MovedCategoryKind.PHOTOS_AND_GALLERIES to MovedCategoryDetail.GALLERIES
        }

        nsid.startsWith("pinksky.") -> {
            MovedCategoryKind.PHOTOS_AND_GALLERIES to MovedCategoryDetail.PHOTOS
        }

        nsid.startsWith("site.standard.") || nsid.startsWith("com.whtwnd.") -> {
            MovedCategoryKind.ARTICLES_AND_WRITING to MovedCategoryDetail.ARTICLES
        }

        nsid == "app.bsky.actor.profile" -> {
            MovedCategoryKind.PROFILE_AND_CONNECTIONS to MovedCategoryDetail.PROFILE_DETAILS
        }

        nsid == "app.bsky.graph.follow" -> {
            MovedCategoryKind.PROFILE_AND_CONNECTIONS to MovedCategoryDetail.FOLLOWS
        }

        nsid.startsWith("app.bsky.graph.") -> {
            MovedCategoryKind.PROFILE_AND_CONNECTIONS to MovedCategoryDetail.CONNECTIONS
        }

        nsid == "app.bsky.feed.like" -> {
            MovedCategoryKind.PROFILE_AND_CONNECTIONS to MovedCategoryDetail.LIKES
        }

        nsid == "app.bsky.feed.repost" -> {
            MovedCategoryKind.PROFILE_AND_CONNECTIONS to MovedCategoryDetail.REPOSTS
        }

        else -> {
            MovedCategoryKind.OTHER_ATMOSPHERE to null
        }
    }

/** Extracts a clean host name from a PDS URL (e.g. `https://bsky.social/` -> `bsky.social`). */
fun formatSourceHost(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return ""
    val withoutScheme =
        trimmed
            .removePrefix("https://")
            .removePrefix("http://")
    return withoutScheme.substringBefore('/').substringBefore('?').trimEnd('/')
}

/** Formats byte sizes cleanly for quota and repo size summaries (e.g. `12.5 MB`). */
fun formatMigrationBytes(bytes: Long): String {
    if (bytes < 0) return "0 B"
    if (bytes < 1_024L) return "$bytes B"
    val kb = bytes / 1_024.0
    if (kb < 1_024.0) return "${roundOneDecimal(kb)} KB"
    val mb = kb / 1_024.0
    if (mb < 1_024.0) return "${roundOneDecimal(mb)} MB"
    val gb = mb / 1_024.0
    return "${roundOneDecimal(gb)} GB"
}

private fun roundOneDecimal(value: Double): String {
    val tenths = kotlin.math.round(value * 10.0).toLong()
    val whole = tenths / 10L
    val frac = kotlin.math.abs(tenths % 10L)
    return if (frac == 0L) "$whole" else "$whole.$frac"
}
