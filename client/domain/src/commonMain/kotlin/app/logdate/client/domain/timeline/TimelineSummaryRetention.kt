package app.logdate.client.domain.timeline

import app.logdate.client.repository.journals.JournalNote
import kotlin.uuid.Uuid

/** Keeps derived context and its complete source provenance separate from provisional displayed entries. */
fun retainAvailableTimelineSummaries(
    previous: Timeline,
    current: Timeline,
): Timeline {
    val previousDays = previous.days.associateBy(TimelineDay::date)
    return current.copy(
        days =
            current.days.map { day ->
                val retained = previousDays[day.date] ?: return@map day
                val pending = day.isSummaryPending
                val provisional = pending && day.isRecentWindow
                val summarySources = retained.retainedSummarySources ?: retained.entries
                val matchingSummary =
                    matchingSources(day.entries.summaryInputs(), summarySources.summaryInputs(), provisional)
                val keepSummary = matchingSummary && day.tldr.isBlank() && retained.tldr.isNotBlank()
                val keepNotice = matchingSummary && pending && retained.summaryUnavailableReason != null
                val keepPeople = matchingSummary && (pending || keepSummary) && retained.people.isNotEmpty()
                val momentSources = retained.retainedMomentSources ?: retained.entries
                val matchingMoments =
                    if (provisional) {
                        matchesProvisionalEnrichment(day.entries, momentSources)
                    } else {
                        day.entries.isNotEmpty() && day.entries.enrichmentInputs() == momentSources.enrichmentInputs()
                    }
                val richerMoments =
                    day.moments.none { it.inferenceSource == MomentInferenceSource.AI_INFERRED } &&
                        retained.moments.any { it.inferenceSource == MomentInferenceSource.AI_INFERRED }
                val keepMoments = matchingMoments && retained.moments.isNotEmpty() && (pending || richerMoments)
                val keepPlaces = provisional && matchingMoments && retained.placesVisited.isNotEmpty()
                day.copy(
                    tldr = if (keepSummary) retained.tldr else day.tldr,
                    summaryUnavailableReason =
                        when {
                            keepSummary -> null
                            keepNotice -> retained.summaryUnavailableReason
                            else -> day.summaryUnavailableReason
                        },
                    people = if (keepPeople) retained.people else day.people,
                    placesVisited = if (keepPlaces) retained.placesVisited else day.placesVisited,
                    moments = if (keepMoments) retained.moments else day.moments,
                    retainedSummarySources =
                        if (keepSummary || keepNotice ||
                            keepPeople
                        ) {
                            summarySources
                        } else {
                            day.retainedSummarySources
                        },
                    retainedMomentSources =
                        if (keepMoments ||
                            keepPlaces
                        ) {
                            momentSources
                        } else {
                            day.retainedMomentSources
                        },
                )
            },
    )
}

private fun <K, V> matchingSources(
    current: Map<K, V>,
    previous: Map<K, V>,
    provisional: Boolean,
): Boolean =
    current.isNotEmpty() &&
        (current == previous || (provisional && current.all { (id, revision) -> previous[id] == revision }))

private fun List<JournalNote>.summaryInputs() =
    associate { note ->
        note.uid to Triple(note.type, note.creationTimestamp, (note as? JournalNote.Text)?.content)
    }

/**
 * Strips sync-only and transcript metadata that does not affect day-level enrichment
 * (summaries, people, unified places, or moment inference).
 */
internal fun JournalNote.normalizedForEnrichment(): JournalNote =
    when (this) {
        is JournalNote.Text -> copy(lastUpdated = creationTimestamp, syncVersion = 0)
        is JournalNote.Handwriting -> copy(lastUpdated = creationTimestamp, syncVersion = 0)
        is JournalNote.Image -> copy(lastUpdated = creationTimestamp, syncVersion = 0)
        is JournalNote.Video -> copy(lastUpdated = creationTimestamp, syncVersion = 0)
        is JournalNote.Audio -> copy(lastUpdated = creationTimestamp, syncVersion = 0, transcript = null)
    }

internal fun List<JournalNote>.enrichmentInputs(): Map<Uuid, JournalNote> =
    associate { note -> note.uid to note.normalizedForEnrichment() }

/**
 * Checks whether every note in a provisional recent-window slice [current] is compatible with the
 * authoritative [previous] notes for the same day, tolerating missing places and empty captions
 * emitted before optional joins settle.
 */
internal fun matchesProvisionalEnrichment(
    current: List<JournalNote>,
    previous: List<JournalNote>,
): Boolean {
    if (current.isEmpty() || previous.isEmpty()) return false
    val previousById = previous.enrichmentInputs()
    return current.all { note ->
        val retained = previousById[note.uid] ?: return@all false
        matchesProvisionalNote(note.normalizedForEnrichment(), retained)
    }
}

private fun matchesProvisionalNote(
    current: JournalNote,
    previous: JournalNote,
): Boolean {
    if (current == previous) return true
    val filledLocation =
        if (current.location?.place == null &&
            current.location?.coordinates == previous.location?.coordinates &&
            previous.location?.place != null
        ) {
            previous.location
        } else {
            current.location
        }
    val aligned =
        when {
            current is JournalNote.Text && previous is JournalNote.Text -> {
                current.copy(location = filledLocation)
            }

            current is JournalNote.Handwriting && previous is JournalNote.Handwriting -> {
                current.copy(location = filledLocation)
            }

            current is JournalNote.Image && previous is JournalNote.Image -> {
                current.copy(
                    location = filledLocation,
                    caption = current.caption.ifEmpty { previous.caption },
                )
            }

            current is JournalNote.Video && previous is JournalNote.Video -> {
                current.copy(
                    location = filledLocation,
                    caption = current.caption.ifEmpty { previous.caption },
                )
            }

            current is JournalNote.Audio && previous is JournalNote.Audio -> {
                current.copy(
                    location = filledLocation,
                    caption = current.caption.ifEmpty { previous.caption },
                )
            }

            else -> {
                return false
            }
        }
    return aligned == previous
}
