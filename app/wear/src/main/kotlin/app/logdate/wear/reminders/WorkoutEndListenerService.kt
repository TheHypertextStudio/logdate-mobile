package app.logdate.wear.reminders

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState
import app.logdate.client.domain.activity.Activity
import app.logdate.client.domain.activity.ActivityTracker
import app.logdate.client.domain.activity.ActivityTransition
import app.logdate.wear.LogDateWearApplication
import app.logdate.wear.launch.awaitWearStartup
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Instant
import app.logdate.client.domain.activity.ActivityKind as AwarenessKind

/** The person's activity as reminders read it. */
enum class ActivityKind {
    EXERCISE,
    PASSIVE,
    ASLEEP,
    UNKNOWN,
}

fun UserActivityState.toActivityKind(): ActivityKind =
    when (this) {
        UserActivityState.USER_ACTIVITY_EXERCISE -> ActivityKind.EXERCISE
        UserActivityState.USER_ACTIVITY_PASSIVE -> ActivityKind.PASSIVE
        UserActivityState.USER_ACTIVITY_ASLEEP -> ActivityKind.ASLEEP
        else -> ActivityKind.UNKNOWN
    }

/** When a workout ended: the change from exercise to passive, at [changedAt]. Null for any other change. */
fun workoutEndedAt(
    previous: ActivityKind?,
    current: ActivityKind,
    changedAt: Instant,
): Instant? = changedAt.takeIf { previous == ActivityKind.EXERCISE && current == ActivityKind.PASSIVE }

/**
 * The activity awareness transitions for Health Services moving from [previous] to [current] at [at]:
 * exercise is movement and asleep is sleep. An unknown reading changes nothing.
 */
fun awarenessTransitions(
    previous: ActivityKind?,
    current: ActivityKind,
    at: Instant,
): List<ActivityTransition> {
    if (current == ActivityKind.UNKNOWN || previous == current) return emptyList()
    return buildList {
        previous?.awarenessKind()?.let { add(ActivityTransition(it, entered = false, at = at)) }
        current.awarenessKind()?.let { add(ActivityTransition(it, entered = true, at = at)) }
    }
}

private fun ActivityKind.awarenessKind(): AwarenessKind? =
    when (this) {
        ActivityKind.EXERCISE -> AwarenessKind.MOVING
        ActivityKind.ASLEEP -> AwarenessKind.SLEEP
        ActivityKind.PASSIVE, ActivityKind.UNKNOWN -> null
    }

/** The last activity Health Services reported, across the listener's short lives. */
interface ActivityTransitionStore {
    fun last(): ActivityKind?

    fun lastChangeAt(): Instant?

    fun record(
        kind: ActivityKind,
        changedAt: Instant,
    )
}

/** [ActivityTransitionStore] in the watch's own SharedPreferences file, [PREFERENCES_NAME]. */
class SharedPreferencesActivityTransitionStore(
    private val preferences: SharedPreferences,
) : ActivityTransitionStore {
    override fun last(): ActivityKind? =
        preferences.getString(KEY_LAST, null)?.let { name ->
            ActivityKind.entries.firstOrNull {
                it.name ==
                    name
            }
        }

    override fun lastChangeAt(): Instant? =
        preferences
            .getLong(KEY_CHANGED_AT, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE }
            ?.let(Instant::fromEpochMilliseconds)

    override fun record(
        kind: ActivityKind,
        changedAt: Instant,
    ) {
        preferences.edit {
            putString(KEY_LAST, kind.name)
            putLong(KEY_CHANGED_AT, changedAt.toEpochMilliseconds())
        }
    }

    companion object {
        const val PREFERENCES_NAME = "wear_activity"
        private const val KEY_LAST = "last_activity"
        private const val KEY_CHANGED_AT = "last_activity_at"
    }
}

/**
 * Turns activity changes into reminders. An unknown reading is skipped, so it never hides the end of a
 * workout that it falls in the middle of.
 *
 * With activity awareness on, each change also feeds [tracker], and a workout that lasted long enough
 * ends in the activity reminder instead of the workout one.
 */
class WorkoutWatcher(
    private val transitions: ActivityTransitionStore,
    private val dispatcher: WatchReminderDispatcher,
    private val experienceEnabled: () -> Boolean = { true },
    private val awaitExperience: suspend () -> Unit = {},
    private val tracker: ActivityTracker? = null,
    private val awarenessEnabled: suspend () -> Boolean = { false },
) {
    private val activation = Mutex()
    private val events = Mutex()

    /** Serializes callbacks while the persisted rollout state loads on a cold process start. */
    suspend fun onActivityWhenReady(
        kind: ActivityKind,
        changedAt: Instant,
    ): Boolean =
        activation.withLock {
            awaitExperience()
            onActivity(kind, changedAt)
        }

    /** @return true when [kind] ended a workout and a reminder was shown. */
    suspend fun onActivity(
        kind: ActivityKind,
        changedAt: Instant,
    ): Boolean =
        events.withLock {
            if (!experienceEnabled() || kind == ActivityKind.UNKNOWN) return@withLock false
            val startedAt = transitions.lastChangeAt()
            if (startedAt?.let { changedAt <= it } == true) return@withLock false
            val previous = transitions.last()
            val endedAt = workoutEndedAt(previous, kind, changedAt)
            transitions.record(kind, changedAt)
            if (tracker == null ||
                !awarenessEnabled()
            ) {
                return@withLock endedAt != null && dispatcher.onWorkoutEnded(endedAt)
            }
            awarenessTransitions(previous, kind, changedAt).forEach { tracker.accept(it) }
            endedAt != null && startedAt != null &&
                dispatcher.onActivityEnded(Activity(AwarenessKind.MOVING, startedAt, endedAt))
        }
}

/** Health Services binds this while reminders are on and reports each change in the person's activity. */
class WorkoutEndListenerService :
    PassiveListenerService(),
    KoinComponent {
    private val watcher: WorkoutWatcher by inject()
    private val applicationScope: CoroutineScope get() = (application as LogDateWearApplication).startupWorkScope

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        val changedAt = Instant.fromEpochMilliseconds(info.stateChangeTime.toEpochMilli())
        applicationScope.launch {
            if (!awaitWearStartup()) return@launch
            if (watcher.onActivityWhenReady(info.userActivityState.toActivityKind(), changedAt)) {
                Napier.i("A workout ended at $changedAt; a reminder was shown")
            }
        }
    }
}
