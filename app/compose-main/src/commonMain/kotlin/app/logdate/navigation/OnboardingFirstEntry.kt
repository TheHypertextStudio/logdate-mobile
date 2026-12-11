package app.logdate.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.editor.navigation.NewEntryFlow
import app.logdate.feature.editor.navigation.NewEntryRequest
import app.logdate.feature.onboarding.ui.FIRST_ENTRY_CREATION_SOURCE
import app.logdate.ui.creation.EntryCreationShape
import app.logdate.ui.navigation.ViewModelsPerVisit
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.theme.FirstLaunchTheme
import kotlinx.serialization.Serializable

/**
 * The first entry, during first launch. It is the new-entry flow in the opening's own colors and
 * type, grown out of the opening's "Add your first memory" button, so the person does not leave
 * the opening's world to write it.
 */
@Serializable
data object OnboardingFirstEntryRoute : NavKey

/**
 * Hosts the first entry. [onBack] runs when the person leaves it without saving, and [onSaved]
 * once it is saved.
 */
internal fun EntryProviderScope<NavKey>.onboardingFirstEntry(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    metadata: Map<String, Any>,
) {
    taggedEntry<OnboardingFirstEntryRoute>(metadata = metadata + ViewModelsPerVisit) {
        FirstLaunchTheme {
            NewEntryFlow(
                request = NewEntryRequest(firstEntry = true),
                onBack = onBack,
                onSaved = onSaved,
                creationSourceId = FIRST_ENTRY_CREATION_SOURCE,
                creationSourceShape = EntryCreationShape.Round,
            )
        }
    }
}
