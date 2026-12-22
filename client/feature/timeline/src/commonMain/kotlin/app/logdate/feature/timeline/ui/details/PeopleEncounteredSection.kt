@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")

package app.logdate.feature.timeline.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.profiles.PersonIcon
import app.logdate.ui.profiles.PersonUiState
import app.logdate.ui.theme.Spacing
import logdate.client.feature.timeline.generated.resources.*
import logdate.client.feature.timeline.generated.resources.Res
import org.jetbrains.compose.resources.stringResource

/**
 * A list of all people the user encountered on a given day.
 */
@Composable
internal fun PeopleEncounteredSection(
    people: List<PersonUiState>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = Spacing.lg),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
    ) {
        Text(stringResource(Res.string.people_encountered), style = MaterialTheme.typography.titleSmall, modifier = Modifier.headingText())
        // One slot for both states, so the empty message and the people row swap in place instead of stacking.
        ContentSwap(targetState = people, contentKey = { it.isNotEmpty() }, label = "PeopleEncountered") { shown ->
            if (shown.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(shown) { person ->
                        ContentSwap(targetState = person.photoUri, label = "PersonIcon") { photoUri ->
                            if (photoUri != null) {
                                PersonIcon(photoUri, person.name)
                            } else {
                                PersonIcon(person.name)
                            }
                        }
                    }
                }
            } else {
                Text(stringResource(Res.string.no_people_encountered), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
