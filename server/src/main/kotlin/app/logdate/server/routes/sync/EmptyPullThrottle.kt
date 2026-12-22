package app.logdate.server.routes.sync

import app.logdate.server.ratelimit.RateLimitPolicy
import app.logdate.server.ratelimit.SlidingWindowRateLimiter
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The header LogDate apps send with their installation's device ID on every sync request. */
const val DEVICE_ID_HEADER = "X-LogDate-Device"

/**
 * How many empty pages one device may get from one change feed in half an hour.
 *
 * A healthy device gets one empty page per feed each time it syncs: on its 30-minute schedule,
 * when the app opens, and when the person refreshes. Twenty leaves room for heavy use. A device
 * stuck in a sync loop asks every minute or every few seconds, and reaches it quickly.
 */
internal val EMPTY_PULL_LIMIT = RateLimitPolicy(maxRequests = 20, windowSeconds = 30 * 60)

/**
 * Slows a device that keeps asking a change feed for changes when there are none.
 *
 * Devices pull each feed (entries, journals, links, drafts, moments, location history) from the
 * cursor their last page returned. While there is something new, every page has content and the
 * cursor moves, so paging through a large first sync never counts. Only empty pages count, per
 * account, device, and feed. Once a device reaches [policy] on a feed, that feed answers 429 with
 * `Retry-After` without reading the database, until its oldest empty page leaves the window.
 *
 * A device that is still moving data starts over on every feed. A sync pass asks all the feeds, and
 * sending or restoring a long location history takes many passes seconds apart, so the entry and
 * journal feeds would otherwise run out while the device is working through its backlog.
 *
 * The device is the one named by [DEVICE_ID_HEADER]. Requests without it, from app versions that
 * do not send it yet, share one count per account and feed.
 */
class EmptyPullThrottle internal constructor(
    private val limiter: SlidingWindowRateLimiter,
    private val policy: RateLimitPolicy,
) {
    /** The change-feed paths counted so far. Every feed has one fixed path, so this stays small. */
    private val feeds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    constructor() : this(SlidingWindowRateLimiter(), EMPTY_PULL_LIMIT)

    /** Answers 429 when this device has used up its empty pages on this feed; returns whether it did. */
    internal suspend fun refuse(
        call: ApplicationCall,
        userId: UUID,
    ): Boolean {
        val key = key(call, userId, call.request.path())
        if (!limiter.isExhausted(key, policy)) return false
        respondRateLimited(call, limiter, key, policy) { retryAfter ->
            "This device asked for changes too often while there were none. Try again in $retryAfter seconds."
        }
        return true
    }

    /** Counts the page this request returned when it was empty; a page with changes starts the device over. */
    internal fun record(
        call: ApplicationCall,
        userId: UUID,
        empty: Boolean,
    ) {
        if (!empty) return madeProgress(call, userId)
        val feed = call.request.path()
        feeds += feed
        limiter.allow(key(call, userId, feed), policy)
    }

    /** Forgets this device's empty pages on every feed, because it just sent or received something. */
    internal fun madeProgress(
        call: ApplicationCall,
        userId: UUID,
    ) {
        feeds.forEach { feed -> limiter.reset(key(call, userId, feed)) }
    }

    private fun key(
        call: ApplicationCall,
        userId: UUID,
        feed: String,
    ): String {
        val device =
            call.request.header(DEVICE_ID_HEADER)?.let { runCatching { UUID.fromString(it).toString() }.getOrNull() }
                ?: "unidentified"
        return "empty-pull:$userId:$device:$feed"
    }
}
