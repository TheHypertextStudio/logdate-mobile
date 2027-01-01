package app.logdate.feature.rewind.ui

import app.logdate.shared.model.RewindContent

/** Connecting words that earlier versions saved as pages of their own. */
private val BARE_CONNECTORS = setOf("And then", "Meanwhile")

/**
 * Whether this has enough to say to be a page of its own.
 *
 * A [RewindContent.PersonalityCard] holds one sum of entries, photos, places and people. The title page and the pages
 * that count them already say each of those, so the sum alone tells nobody anything. Rewinds saved earlier also hold
 * pages with nothing but "And then".
 */
internal fun RewindContent.fillsAPage(): Boolean =
    when (this) {
        is RewindContent.PersonalityCard -> false
        is RewindContent.Transition -> transitionText.isNotBlank() && transitionText.trim() !in BARE_CONNECTORS
        else -> true
    }
