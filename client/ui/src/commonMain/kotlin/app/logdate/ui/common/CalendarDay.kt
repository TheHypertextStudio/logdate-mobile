package app.logdate.ui.common

import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.formatting.spokenDate
import kotlinx.datetime.LocalDate

/**
 * Makes a calendar cell one choice in a calendar and names it by its full date.
 *
 * A cell draws only a number, so without this a screen reader says "27" for two different months.
 *
 * @param detail What the cell's dots mean, such as "2 events".
 */
@Composable
fun Modifier.calendarDay(
    date: LocalDate,
    selected: Boolean,
    onClick: () -> Unit,
    today: LocalDate = LocalToday.current,
    detail: String? = null,
): Modifier {
    val description = listOfNotNull(date.spokenDate(today), detail).joinToString(", ")
    return selectable(selected = selected, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }
}
