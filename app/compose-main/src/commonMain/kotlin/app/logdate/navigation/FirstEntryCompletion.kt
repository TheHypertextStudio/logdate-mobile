package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.editor.navigation.completeEditorVisit
import app.logdate.feature.onboarding.navigation.AfterFirstEntry

/**
 * Saving the first entry hands off to the setup steps that follow it, not to Home.
 *
 * First launch opens the editor before any setup step, so onboarding is not finished yet: the
 * account, places, notification and watch steps still run, and the completion step saves that
 * onboarding is done before Home opens. The opening is not kept below them, since the entry it
 * led to is already saved.
 */
internal fun MutableList<NavKey>.completeFirstEntry(saved: EntryEditorRoute) {
    completeEditorVisit(saved, AfterFirstEntry)
}

/** The same hand-off from [OnboardingFirstEntryRoute], the first entry in the opening's colors. */
internal fun MutableList<NavKey>.completeFirstEntry() {
    clear()
    add(AfterFirstEntry)
}

/** Replaces the top entry with [route], so Back skips the entry it replaced. */
internal fun MutableList<NavKey>.replaceTop(route: NavKey) {
    if (isEmpty()) {
        add(route)
    } else {
        set(lastIndex, route)
    }
}
