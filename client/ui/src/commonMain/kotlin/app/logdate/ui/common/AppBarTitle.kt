@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * A screen's title in an app bar that has room for one line.
 *
 * At large text sizes the title shrinks to fit before it is cut off, because the bar can't grow. A
 * screen reader finds it as a heading.
 */
@Composable
fun AppBarTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.headingText(),
        autoSize = TextAutoSize.StepBased(minFontSize = MIN_TITLE_SIZE, maxFontSize = LocalTextStyle.current.fontSize),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private val MIN_TITLE_SIZE = 14.sp
