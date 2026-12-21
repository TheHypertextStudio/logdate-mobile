@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import app.logdate.ui.common.MarkdownText

/** Rewinds render white ink on darkroom surfaces and dark ink on warm instant-print paper. */
@Composable
fun RewindRichMemoryText(
    content: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    textColor: Color = Color.White,
    useDarkColorScheme: Boolean = true,
) {
    val scheme =
        if (useDarkColorScheme) {
            darkColorScheme()
        } else {
            lightColorScheme(primary = Color(0xFF7B3E30))
        }
    MaterialTheme(colorScheme = scheme) {
        // The shared reader treats HTML as text and embedded images as alt text.
        MarkdownText(content, modifier, textStyle.copy(color = textColor))
    }
}
