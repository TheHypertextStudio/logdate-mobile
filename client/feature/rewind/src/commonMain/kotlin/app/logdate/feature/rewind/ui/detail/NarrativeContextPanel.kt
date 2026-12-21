@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.rewind.ui.PanelBackdrop
import app.logdate.shared.model.DatedExcerpt
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import coil3.compose.AsyncImage

/**
 * Renders a narrative beat panel. When structured metadata ([dateRangeLabel], [excerpts], or
 * [tally]) is attached, displays an editorial darkroom spread with concrete dated excerpts;
 * otherwise falls back to centered narrative copy.
 */
@Composable
fun NarrativeContextPanel(
    contextText: String,
    backdrop: PanelBackdrop,
    modifier: Modifier = Modifier,
    dateRangeLabel: String = "",
    excerpts: List<DatedExcerpt> = emptyList(),
    tally: List<String> = emptyList(),
) {
    val isPhoto = backdrop is PanelBackdrop.Photo
    val hasRichContent = dateRangeLabel.isNotBlank() || excerpts.isNotEmpty() || tally.isNotEmpty()
    Box(
        modifier = modifier.fillMaxSize().background(Color(0xFF1C1118)),
        contentAlignment = Alignment.Center,
    ) {
        ContentSwap(targetState = backdrop, modifier = Modifier.fillMaxSize(), contentKey = { it is PanelBackdrop.Photo }) { current ->
            when (current) {
                is PanelBackdrop.Photo -> {
                    AsyncImage(
                        model = current.uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alpha = if (hasRichContent) 0.28f else 1f,
                    )
                }

                is PanelBackdrop.SolidColor -> {
                    Presence(
                        visible = !hasRichContent,
                        axis = PresenceAxis.None,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(Modifier.fillMaxSize().background(Color(current.argb)))
                    }
                }

                PanelBackdrop.ThemeDefault -> {
                    Presence(
                        visible = !hasRichContent,
                        axis = PresenceAxis.None,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }

        ContentSwap(
            targetState = hasRichContent,
            modifier = Modifier.fillMaxSize(),
        ) { showRichContent ->
            if (showRichContent) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 72.dp),
                ) {
                    Column(modifier = Modifier.widthIn(max = 780.dp).align(Alignment.CenterHorizontally).fillMaxWidth()) {
                        Presence(visible = dateRangeLabel.isNotBlank()) {
                            Column {
                                Text(
                                    text = dateRangeLabel.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFF1C4A3),
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                        val lines = contextText.lines().filter { it.isNotBlank() }
                        val heading = lines.firstOrNull().orEmpty()
                        val body = lines.drop(1).joinToString("\n")
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color(0xFFFFF3E6),
                            fontWeight = FontWeight.SemiBold,
                        )
                        Presence(visible = body.isNotBlank()) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = body,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 26.sp),
                                    color = Color(0xCCFFF3E6),
                                )
                            }
                        }
                        Presence(visible = excerpts.isNotEmpty()) {
                            Column {
                                Spacer(Modifier.height(22.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    excerpts.forEach { excerpt ->
                                        Column {
                                            Row(horizontalArrangement = PresenceArrangement.spacedBy(12.dp)) {
                                                Text(
                                                    text = excerpt.dateLabel,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = Color(0xFFF1C4A3),
                                                )
                                                val meta =
                                                    listOf(excerpt.timeLabel, excerpt.placeLabel)
                                                        .filter { it.isNotBlank() }
                                                        .joinToString(", ")
                                                Presence(
                                                    value = meta.takeIf { it.isNotBlank() },
                                                    axis = PresenceAxis.Horizontal,
                                                ) { shownMeta ->
                                                    Text(
                                                        text = shownMeta,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = Color(0x99FFF3E6),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "\u201C${excerpt.text}\u201D",
                                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                                                color = Color(0xE6FFF3E6),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Presence(visible = tally.isNotEmpty()) {
                            Column {
                                Spacer(Modifier.height(18.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    tally.forEach { stat ->
                                        Text(
                                            text = stat,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color(0xFFF1C4A3),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .padding(horizontal = 32.dp)
                                .background(if (isPhoto) Color.Black.copy(alpha = 0.6f) else Color.Transparent)
                                .padding(32.dp),
                    ) {
                        Text(
                            text = contextText,
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (!isPhoto) MaterialTheme.colorScheme.onPrimary else Color.White,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold,
                            lineHeight = MaterialTheme.typography.headlineLarge.lineHeight * 1.3f,
                        )
                    }
                }
            }
        }
    }
}
