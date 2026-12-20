package app.logdate.client.intelligence.narrative

import app.logdate.shared.model.DatedExcerpt
import app.logdate.shared.model.MediaGroupItem
import app.logdate.shared.model.NarrativeOrigin
import app.logdate.shared.model.PeriodBucket
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.TopListEntry
import app.logdate.shared.model.TopListKind
import app.logdate.shared.model.Transcript
import app.logdate.shared.model.YearNarrative
import io.github.aakira.napier.Napier
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Composes an annual Rewind using the exact same [RewindContent] building blocks as any other
 * Rewind period, selecting monthly buckets and chapter beats instead of creating an isolated engine.
 */
class AnnualRewindSequencer {
    fun sequence(
        narrative: YearNarrative,
        weeklyRewinds: List<Rewind>,
        year: Int,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<RewindContent> {
        Napier.d(
            "Sequencing annual rewind for $year (${narrative.origin}): " +
                "${narrative.chapters.size} chapters, ${weeklyRewinds.size} weekly rewinds",
        )
        if (weeklyRewinds.isEmpty()) return emptyList()
        val now = weeklyRewinds.last().endDate
        val earliest = weeklyRewinds.first().startDate
        val isLocal = narrative.origin == NarrativeOrigin.LOCAL_HEURISTIC

        val totalsTally = buildTotalsTally(weeklyRewinds)

        val panels =
            buildList {
                if (!isLocal) {
                    add(
                        RewindContent.NarrativeContext(
                            timestamp = earliest,
                            sourceId = Uuid.random(),
                            contextText = narrative.overallNarrative,
                            dateRangeLabel = "$year",
                            tally = totalsTally,
                        ),
                    )
                } else if (narrative.yearThemes.isNotEmpty()) {
                    add(
                        RewindContent.NarrativeContext(
                            timestamp = earliest,
                            sourceId = Uuid.random(),
                            contextText = narrative.yearThemes.joinToString(", "),
                            dateRangeLabel = "$year",
                            tally = totalsTally,
                        ),
                    )
                }

                val monthlyBuckets = buildMonthlyBuckets(weeklyRewinds, timeZone)
                if (monthlyBuckets.size >= 2) {
                    add(
                        RewindContent.PeriodBreakdown(
                            timestamp = earliest,
                            sourceId = Uuid.random(),
                            heading = "$year, month by month",
                            buckets = monthlyBuckets,
                        ),
                    )
                }

                if (narrative.emotionalArc.isNotBlank()) {
                    add(
                        RewindContent.Transition(
                            timestamp = earliest,
                            sourceId = Uuid.random(),
                            transitionText = narrative.emotionalArc,
                        ),
                    )
                }

                narrative.chapters.take(MAX_CHAPTER_PANELS).forEach { chapter ->
                    add(
                        RewindContent.NarrativeContext(
                            timestamp = chapterTimestamp(chapter.keyWeekIndices, weeklyRewinds),
                            sourceId = Uuid.random(),
                            contextText = "${chapter.name}\n${chapter.summary}",
                            backgroundImage = pickChapterImage(chapter.keyWeekIndices, weeklyRewinds),
                            dateRangeLabel = chapter.monthRange,
                            excerpts = pickChapterExcerpts(chapter.keyWeekIndices, weeklyRewinds, timeZone),
                        ),
                    )
                }

                addAll(buildPhotoDiptych(weeklyRewinds, timeZone, now))

                addAll(buildFeaturedAudio(weeklyRewinds))

                val topPeople = buildTopPeopleItems(weeklyRewinds)
                if (topPeople.isNotEmpty()) {
                    add(
                        RewindContent.TopList(
                            timestamp = now,
                            sourceId = Uuid.random(),
                            kind = TopListKind.PEOPLE,
                            items = topPeople,
                        ),
                    )
                }

                val bestQuote =
                    weeklyRewinds
                        .flatMap { it.metadata.highlightedQuotes }
                        .firstOrNull()
                if (bestQuote != null) {
                    add(
                        RewindContent.TextNote(
                            timestamp = now,
                            sourceId = runCatching { Uuid.parse(bestQuote.sourceEntryId) }.getOrElse { Uuid.random() },
                            content = "\u201C${bestQuote.text}\u201D",
                        ),
                    )
                }

                if (!isLocal) {
                    val closingSentence =
                        narrative.overallNarrative
                            .split(". ")
                            .lastOrNull()
                            ?.trim()
                            .orEmpty()
                    if (closingSentence.isNotBlank() && closingSentence != narrative.overallNarrative.trim()) {
                        add(
                            RewindContent.NarrativeContext(
                                timestamp = now,
                                sourceId = Uuid.random(),
                                contextText = closingSentence,
                            ),
                        )
                    }
                }
            }

        Napier.d("Generated ${panels.size} panels for annual rewind")
        return panels
    }

    private fun buildTotalsTally(weeklyRewinds: List<Rewind>): List<String> {
        val entries = weeklyRewinds.sumOf { w -> w.content.count { it is RewindContent.TextNote } }
        val photos = weeklyRewinds.sumOf { w -> w.content.count { it is RewindContent.Image || it is RewindContent.Video } }
        val voice = weeklyRewinds.sumOf { w -> w.content.count { it is RewindContent.AudioNote } }
        return buildList {
            if (entries > 0) add("$entries entries")
            if (photos > 0) add("$photos photos")
            if (voice > 0) add("$voice voice memos")
        }
    }

    private fun buildMonthlyBuckets(
        weeklyRewinds: List<Rewind>,
        timeZone: TimeZone,
    ): List<PeriodBucket> {
        val grouped =
            weeklyRewinds.groupBy { rewind ->
                rewind.startDate.toLocalDateTime(timeZone).month
            }
        return grouped.entries
            .sortedBy { it.key.ordinal }
            .map { (month, weeks) ->
                val allContent = weeks.flatMap { it.content }
                val textNotes = allContent.filterIsInstance<RewindContent.TextNote>()
                val mediaCount = allContent.count { it is RewindContent.Image || it is RewindContent.Video }
                val voiceCount = allContent.count { it is RewindContent.AudioNote }
                val firstQuote =
                    weeks
                        .firstNotNullOfOrNull {
                            it.metadata.highlightedQuotes
                                .firstOrNull()
                                ?.text
                        }.orEmpty()
                val leadWeek = weeks.maxBy { it.content.size }
                val summary =
                    weeks
                        .flatMap { it.content.filterIsInstance<RewindContent.NarrativeContext>() }
                        .firstOrNull { it.contextText.isNotBlank() }
                        ?.contextText
                        ?: leadWeek.title
                PeriodBucket(
                    shortLabel = monthShortName(month),
                    label = monthDisplayName(month),
                    title = leadWeek.title,
                    summary =
                        summary
                            .lines()
                            .lastOrNull()
                            ?.take(220)
                            .orEmpty(),
                    quote = firstQuote,
                    entryCount = textNotes.size.coerceAtLeast(weeks.size),
                    photoCount = mediaCount,
                    audioCount = voiceCount,
                    colorSeed = month.ordinal,
                )
            }
    }

    private fun chapterTimestamp(
        keyWeekIndices: List<Int>,
        weeklyRewinds: List<Rewind>,
    ): Instant =
        keyWeekIndices
            .asSequence()
            .mapNotNull { weeklyRewinds.getOrNull(it)?.startDate }
            .firstOrNull()
            ?: weeklyRewinds.first().startDate

    private fun pickChapterExcerpts(
        keyWeekIndices: List<Int>,
        weeklyRewinds: List<Rewind>,
        timeZone: TimeZone,
    ): List<DatedExcerpt> {
        val weeks = keyWeekIndices.mapNotNull { weeklyRewinds.getOrNull(it) }
        val textExcerpts =
            weeks
                .flatMap { week ->
                    val location = week.metadata.locationSummary.primaryLocation
                    week.content.filterIsInstance<RewindContent.TextNote>().map { note ->
                        val local = note.timestamp.toLocalDateTime(timeZone)
                        DatedExcerpt(
                            dateLabel = "${monthDisplayName(local.month).uppercase()} ${local.day}",
                            placeLabel = location,
                            text = note.content.trim().take(200),
                        )
                    }
                }.filter { it.text.isNotBlank() }
                .take(2)
        if (textExcerpts.isNotEmpty()) return textExcerpts

        return weeks
            .mapNotNull { week ->
                val quote = week.metadata.highlightedQuotes.firstOrNull() ?: return@mapNotNull null
                val local = week.startDate.toLocalDateTime(timeZone)
                DatedExcerpt(
                    dateLabel = "${monthDisplayName(local.month).uppercase()} ${local.day}",
                    placeLabel = week.metadata.locationSummary.primaryLocation,
                    text = quote.text,
                )
            }.take(2)
    }

    private fun buildPhotoDiptych(
        weeklyRewinds: List<Rewind>,
        timeZone: TimeZone,
        timestamp: Instant,
    ): List<RewindContent> {
        val distinctWeekPhotos =
            weeklyRewinds.mapNotNull { week ->
                val img =
                    week.content.filterIsInstance<RewindContent.Image>().maxByOrNull { it.significanceScore }
                        ?: return@mapNotNull null
                val local = img.timestamp.toLocalDateTime(timeZone)
                MediaGroupItem(
                    sourceId = img.sourceId,
                    uri = img.uri,
                    dateLabel = "${monthDisplayName(local.month)} ${local.day}",
                    placeLabel = week.metadata.locationSummary.primaryLocation,
                    title = week.title,
                    quote =
                        img.caption.ifBlank {
                            week.metadata.highlightedQuotes
                                .firstOrNull()
                                ?.text
                                .orEmpty()
                        },
                )
            }
        if (distinctWeekPhotos.size < 2) return emptyList()
        val pair = listOf(distinctWeekPhotos.first(), distinctWeekPhotos.last())
        return listOf(
            RewindContent.MediaGroup(
                timestamp = timestamp,
                sourceId = Uuid.random(),
                items = pair,
            ),
        )
    }

    private fun buildFeaturedAudio(weeklyRewinds: List<Rewind>): List<RewindContent> =
        listOfNotNull(
            weeklyRewinds
                .asSequence()
                .flatMap { it.content.asSequence() }
                .filterIsInstance<RewindContent.AudioNote>()
                .sortedByDescending { if (it.transcript is Transcript.Available) 1 else 0 }
                .firstOrNull(),
        )

    private fun buildTopPeopleItems(weeklyRewinds: List<Rewind>): List<TopListEntry> {
        val appearancesByPerson = linkedMapOf<String, MutableList<Rewind>>()
        weeklyRewinds.forEach { week ->
            week.metadata.peopleHighlighted.forEach { person ->
                appearancesByPerson.getOrPut(person) { mutableListOf() }.add(week)
            }
        }
        return appearancesByPerson.entries
            .sortedByDescending { it.value.size }
            .take(5)
            .map { (name, weeks) ->
                val sampleWeek = weeks.first()
                val place = sampleWeek.metadata.locationSummary.primaryLocation
                TopListEntry.Person(
                    label = name,
                    subtitle = "${weeks.size} ${if (weeks.size == 1) "week" else "weeks"}",
                    count = weeks.size,
                    detail = if (place.isNotBlank()) "${sampleWeek.title} ($place)" else sampleWeek.title,
                )
            }
    }

    private fun pickChapterImage(
        keyWeekIndices: List<Int>,
        weeklyRewinds: List<Rewind>,
    ): String =
        keyWeekIndices
            .asSequence()
            .mapNotNull { idx -> weeklyRewinds.getOrNull(idx) }
            .flatMap { it.content.asSequence() }
            .filterIsInstance<RewindContent.Image>()
            .firstOrNull()
            ?.uri
            .orEmpty()

    private fun monthDisplayName(month: Month): String =
        when (month) {
            Month.JANUARY -> "January"
            Month.FEBRUARY -> "February"
            Month.MARCH -> "March"
            Month.APRIL -> "April"
            Month.MAY -> "May"
            Month.JUNE -> "June"
            Month.JULY -> "July"
            Month.AUGUST -> "August"
            Month.SEPTEMBER -> "September"
            Month.OCTOBER -> "October"
            Month.NOVEMBER -> "November"
            Month.DECEMBER -> "December"
        }

    private fun monthShortName(month: Month): String = monthDisplayName(month).take(1)

    private companion object {
        private const val MAX_CHAPTER_PANELS = 4
    }
}
