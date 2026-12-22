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
import app.logdate.ui.common.headingText
import app.logdate.util.formatMonthYearLocalized
import kotlinx.datetime.YearMonth

/**
 * Names the month above its photos, in the person's own language, with the year a little lighter.
 *
 * @param actions What a screen reader offers here for the photos below.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun DateGroupHeader(
    month: YearMonth,
    modifier: Modifier = Modifier,
    actions: List<CustomAccessibilityAction> = emptyList(),
) {
    val name = formatMonthYearLocalized(month)
    val yearColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = remember(name, yearColor) { monthTitle(name, year = month.year.toString(), yearColor) },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .headingText()
                .semantics { customActions = actions }
                .padding(horizontal = 16.dp, vertical = 12.dp),
    )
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
