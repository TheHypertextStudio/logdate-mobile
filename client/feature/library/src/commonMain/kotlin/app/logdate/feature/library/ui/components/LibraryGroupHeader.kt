package app.logdate.feature.library.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.ui.common.headingText
import app.logdate.util.formatMonthYearLocalized
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_no_place
import org.jetbrains.compose.resources.stringResource

/**
 * Names a month or a place above what belongs to it. A month is in the person's own language, with the
 * year a little lighter.
 *
 * @param actions What a screen reader offers here for the photos below.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun LibraryGroupHeader(
    title: LibraryGroupTitle,
    modifier: Modifier = Modifier,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val yearColor = MaterialTheme.colorScheme.onSurfaceVariant
    val noPlace = stringResource(Res.string.library_no_place)
    Text(
        text = remember(title, yearColor, noPlace) { title.words(yearColor, noPlace) },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .headingText()
                .semantics { customActions = actions }
                .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** What this title says. [noPlace] stands for things without a place. */
internal fun LibraryGroupTitle.words(
    yearColor: Color,
    noPlace: String,
): AnnotatedString =
    when (this) {
        is LibraryGroupTitle.Month -> monthTitle(formatMonthYearLocalized(month), year = month.year.toString(), yearColor)
        is LibraryGroupTitle.Place -> AnnotatedString(name ?: noPlace)
    }

/** Languages put the year before or after the month, so it is found in [name] rather than added. */
private fun monthTitle(
    name: String,
    year: String,
    yearColor: Color,
): AnnotatedString =
    buildAnnotatedString {
        append(name.replaceFirstChar { it.titlecase() })
        val start = name.indexOf(year)
        if (start >= 0) addStyle(SpanStyle(color = yearColor), start, start + year.length)
    }
