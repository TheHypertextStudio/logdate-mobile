package app.logdate.feature.rewind.ui

import app.logdate.client.sharing.RewindStatsSummary
import app.logdate.feature.rewind.ui.detail.RewindStatsShareRequest
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.RewindSocialPreset

internal fun buildRewindStatsSummary(
    rewind: Rewind,
    request: RewindStatsShareRequest,
): RewindStatsSummary {
    val visibleContent = rewind.content.filter { it.sourceId !in rewind.hiddenSourceIds }
    val textCount = visibleContent.count { it is RewindContent.TextNote }
    val photoCount = visibleContent.count { it is RewindContent.Image || it is RewindContent.Video }
    val peopleCount = rewind.metadata.peopleHighlighted.size
    val photoUris =
        visibleContent
            .flatMap { item ->
                when (item) {
                    is RewindContent.Image -> listOf(item.uri)
                    is RewindContent.MediaGroup -> item.items.map { it.uri }
                    else -> emptyList()
                }
            }.distinct()
            .take(6)

    val counters =
        buildList {
            if (textCount > 0) add(RewindStatsSummary.Counter(request.entriesLabel, textCount))
            if (photoCount > 0) add(RewindStatsSummary.Counter(request.photosLabel, photoCount))
            if (peopleCount > 0) add(RewindStatsSummary.Counter(request.peopleLabel, peopleCount))
        }

    val highlights =
        buildList {
            rewind.metadata.detectedActivities
                .firstOrNull()
                ?.name
                ?.let { activity ->
                    add(
                        RewindStatsSummary.Highlight(
                            heading = request.themeHeadingLabel,
                            value = activity.lowercase().replace('_', ' '),
                        ),
                    )
                }
            val primaryLocation = rewind.metadata.locationSummary.primaryLocation
            if (primaryLocation.isNotBlank()) {
                add(
                    RewindStatsSummary.Highlight(
                        heading = request.locationHeadingLabel,
                        value = primaryLocation,
                    ),
                )
            }
        }

    return RewindStatsSummary(
        title = rewind.title,
        subtitle = request.subtitle,
        counters = counters,
        highlights = highlights,
        accentSeed = rewind.uid.hashCode(),
        photoUris = photoUris,
        closingNote = rewind.closingNote,
        annualEdition = rewind.socialPreset == RewindSocialPreset.ANNUAL_EDITION,
    )
}
