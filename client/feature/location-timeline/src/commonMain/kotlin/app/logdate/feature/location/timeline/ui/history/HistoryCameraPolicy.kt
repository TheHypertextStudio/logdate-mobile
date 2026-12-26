package app.logdate.feature.location.timeline.ui.history

internal fun shouldFitHistoryDay(
    fitted: Boolean,
    hasCoordinates: Boolean,
): Boolean = !fitted && hasCoordinates

/** Whether to fit the day again after the room around the map changed. A camera moved elsewhere stays where it is. */
internal fun shouldRefitHistoryDay(
    loaded: Boolean,
    showsWholeDay: Boolean,
    hasCoordinates: Boolean,
): Boolean = loaded && showsWholeDay && hasCoordinates

internal fun shouldMoveHistoryCamera(
    loaded: Boolean,
    previous: String?,
    selected: String?,
): Boolean = loaded && selected != null && selected != previous

internal fun advanceHistorySelection(
    loaded: Boolean,
    previous: String?,
    selected: String?,
): String? = if (loaded) selected else previous
