@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.client.text.asString
import app.logdate.feature.rewind.ui.AudioNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.AudioPanelPlaybackUiState
import app.logdate.feature.rewind.ui.BasicTextRewindPanelUiState
import app.logdate.feature.rewind.ui.BigStatisticRewindPanelUiState
import app.logdate.feature.rewind.ui.HighlightedQuoteRewindPanelUiState
import app.logdate.feature.rewind.ui.ImageRewindPanelUiState
import app.logdate.feature.rewind.ui.LocationMapRewindPanelUiState
import app.logdate.feature.rewind.ui.MediaGroupRewindPanelUiState
import app.logdate.feature.rewind.ui.NarrativeContextRewindPanelUiState
import app.logdate.feature.rewind.ui.PanelBackdrop
import app.logdate.feature.rewind.ui.PeriodBreakdownRewindPanelUiState
import app.logdate.feature.rewind.ui.ReflectionPromptRewindPanelUiState
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.feature.rewind.ui.SubtitledRewindPanelUiState
import app.logdate.feature.rewind.ui.TextNoteRewindPanelUiState
import app.logdate.feature.rewind.ui.TopListRewindPanelUiState
import app.logdate.feature.rewind.ui.TransitionRewindPanelUiState
import app.logdate.feature.rewind.ui.WeatherChipUiState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.workspace.LocalWorkspacePlaybackInsets
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.*
import logdate.client.feature.rewind.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * Main content renderer for rewind story panels.
 *
 * This composable handles rendering different types of rewind panel content within
 * the Instagram Stories-like interface. It provides a consistent visual framework
 * while allowing for diverse content types.
 *
 * ## Supported Panel Types:
 * - **BasicTextRewindPanelUiState**: Simple text with background
 * - **SubtitledRewindPanelUiState**: Title/subtitle with optional background image
 * - **BigStatisticRewindPanelUiState**: Large statistic display with description
 *
 * ## Design Principles:
 * - **Consistent Layout**: All panels follow similar spacing and typography patterns
 * - **Visual Hierarchy**: Clear distinction between titles, subtitles, and body content
 * - **Background Flexibility**: Supports both solid colors and background images
 * - **Readability**: Text uses localized scrims for legibility over images
 *
 * @param panel The rewind panel data to render
 * @param modifier Modifier for customizing the content container
 */
@Composable
fun RewindStoryContent(
    panel: RewindPanelUiState,
    modifier: Modifier = Modifier,
    audioPlaybackState: AudioPanelPlaybackUiState = AudioPanelPlaybackUiState.Idle,
    onToggleAudioPlayback: (Uuid, String) -> Unit = { _, _ -> },
) {
    ContentSwap(targetState = panel, contentKey = { it::class }) { shown ->
        when (shown) {
            is BasicTextRewindPanelUiState -> {
                BasicTextPanel(
                    text = shown.text,
                    backdrop = shown.backdrop,
                    modifier = modifier,
                )
            }

            is SubtitledRewindPanelUiState -> {
                SubtitledPanel(
                    title = shown.title,
                    subtitle = shown.subtitle.asString(),
                    backdrop = shown.backdrop,
                    weatherChip = shown.weatherChip,
                    modifier = modifier,
                )
            }

            is BigStatisticRewindPanelUiState -> {
                StatisticPanel(
                    title = shown.title,
                    statistic = shown.statistic,
                    units = shown.units.asString(),
                    description = shown.description.asString(),
                    backdrop = shown.backdrop,
                    modifier = modifier,
                )
            }

            is TextNoteRewindPanelUiState -> {
                val backgroundColor =
                    when (val bg = shown.backdrop) {
                        is PanelBackdrop.SolidColor -> Color(bg.argb)

                        PanelBackdrop.ThemeDefault,
                        is PanelBackdrop.Photo,
                        -> Color(0xFF1A1A1A)
                    }
                val backgroundImageUri = (shown.backdrop as? PanelBackdrop.Photo)?.uri
                TextNotePanel(
                    content = shown.content,
                    dateFormatted = shown.dateFormatted.asString(),
                    backgroundColor = backgroundColor,
                    backgroundImageUri = backgroundImageUri,
                    modifier = modifier,
                    memoryId = shown.sourceId.toString(),
                )
            }

            is ImageRewindPanelUiState -> {
                ImageNotePanel(
                    imageUri = shown.imageUri,
                    caption = shown.caption,
                    dateFormatted = shown.dateFormatted.asString(),
                    isVideoFrame = shown.isVideoFrame,
                    modifier = modifier,
                    memoryId = shown.sourceId.toString(),
                )
            }

            is NarrativeContextRewindPanelUiState -> {
                NarrativeContextPanel(
                    contextText = shown.contextText,
                    backdrop = shown.backdrop,
                    modifier = modifier,
                    dateRangeLabel = shown.dateRangeLabel,
                    excerpts = shown.excerpts,
                    tally = shown.tally,
                )
            }

            is PeriodBreakdownRewindPanelUiState -> {
                PeriodBreakdownPanel(
                    heading = shown.heading,
                    subtitle = shown.subtitle,
                    buckets = shown.buckets,
                    modifier = modifier,
                )
            }

            is MediaGroupRewindPanelUiState -> {
                MediaGroupPanel(
                    caption = shown.caption,
                    items = shown.items,
                    modifier = modifier,
                )
            }

            is TopListRewindPanelUiState -> {
                TopListPanel(
                    kind = shown.kind,
                    items = shown.items,
                    modifier = modifier,
                )
            }

            is TransitionRewindPanelUiState -> {
                TransitionPanel(
                    transitionText = shown.transitionText,
                    modifier = modifier,
                )
            }

            is HighlightedQuoteRewindPanelUiState -> {
                HighlightedQuotePanel(
                    text = shown.text,
                    whyItHits = shown.whyItHits,
                    accentSeed = shown.accentSeed,
                    modifier = modifier,
                )
            }

            is ReflectionPromptRewindPanelUiState -> {
                ReflectionPromptPanel(
                    observation = shown.observation,
                    invitation = shown.invitation,
                    accentSeed = shown.accentSeed,
                    modifier = modifier,
                    replyState = shown.replyState,
                )
            }

            is LocationMapRewindPanelUiState -> {
                LocationMapPanel(
                    points = shown.points,
                    title = shown.title.asString(),
                    subtitle = shown.subtitle.asString(),
                    accentSeed = shown.accentSeed,
                    modifier = modifier,
                )
            }

            is AudioNoteRewindPanelUiState -> {
                val activePlayback = audioPlaybackState as? AudioPanelPlaybackUiState.Playing
                val isPlaying = activePlayback?.sourceId == shown.sourceId
                AudioNotePanel(
                    sourceId = shown.sourceId,
                    uri = shown.uri,
                    durationMs = shown.durationMs,
                    transcript = shown.transcript,
                    dateFormatted = shown.dateFormatted.asString(),
                    recordedAt = shown.timestamp,
                    cachedAmplitudes = shown.cachedAmplitudes,
                    isPlaying = isPlaying,
                    playbackProgress = if (isPlaying) activePlayback.progress else 0f,
                    onTogglePlayback = onToggleAudioPlayback,
                    modifier = modifier,
                )
            }

            // Add this catch-all branch for any future panel types
            else -> {
                // This should never happen with the current implementation
                Box(
                    modifier = modifier.fillMaxSize().background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.unsupported_panel_type),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

/** The ink that stays readable on this backdrop. Photos put their own dark shade behind the text. */
private fun PanelBackdrop.contentColor(onTheme: Color): Color =
    when (this) {
        PanelBackdrop.ThemeDefault -> onTheme
        is PanelBackdrop.SolidColor -> readableInkOn(Color(argb))
        is PanelBackdrop.Photo -> Color.White
    }

/** Black or white, whichever contrasts more with [background]. One of them always reaches 4.5:1. */
internal fun readableInkOn(background: Color): Color = if (background.luminance() > EQUAL_CONTRAST_LUMINANCE) Color.Black else Color.White

/** The luminance at which black and white text contrast equally. */
private const val EQUAL_CONTRAST_LUMINANCE = 0.179f

/**
 * A simple text panel with optional background image.
 *
 * Displays centered text content with flexible background options. When a background
 * image is provided, keeps contrast behind its text without darkening the whole image.
 *
 * ## Visual Design:
 * - **Typography**: Uses headline medium for prominent text display
 * - **Alignment**: Centers text both horizontally and vertically
 * - **Background**: Supports both solid colors and images with overlay
 * - **Padding**: Generous margins for comfortable reading
 *
 * @param text The main text content to display
 * @param backdrop Panel background styling (theme default, solid color, or photo)
 * @param modifier Modifier for customizing the panel container
 */
@Composable
private fun BasicTextPanel(
    text: String,
    backdrop: PanelBackdrop,
    modifier: Modifier = Modifier,
) {
    val isPhoto = backdrop is PanelBackdrop.Photo
    val contentColor = backdrop.contentColor(onTheme = MaterialTheme.colorScheme.onPrimary)
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        // Background
        ContentSwap(targetState = backdrop, modifier = Modifier.fillMaxSize(), contentKey = { it is PanelBackdrop.Photo }) { current ->
            when (current) {
                is PanelBackdrop.Photo -> {
                    AsyncImage(
                        model = current.uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }

                is PanelBackdrop.SolidColor -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color(current.argb)),
                    )
                }

                PanelBackdrop.ThemeDefault -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        // Content
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 38.sp),
            color = contentColor,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .padding(24.dp)
                    .background(
                        if (isPhoto) {
                            Color.Black.copy(alpha = 0.6f)
                        } else {
                            Color.Transparent
                        },
                    ).padding(16.dp),
        )
    }
}

/**
 * A title/subtitle panel with optional background image.
 *
 * Displays hierarchical text content with a title and subtitle in a visually
 * appealing layout. Optimized for storytelling with clear content hierarchy.
 *
 * ## Content Hierarchy:
 * - **Title**: Large, bold text for primary message
 * - **Subtitle**: Medium-sized text for supporting details
 * - **Layout**: Vertically stacked with appropriate spacing
 *
 * ## Background Support:
 * - **Image**: When provided, displays as full-screen background with overlay
 * - **Fallback**: Uses primary container color when no image available
 *
 * @param title Primary headline text
 * @param subtitle Supporting descriptive text
 * @param backdrop Panel background styling (theme default, solid color, or photo)
 * @param modifier Modifier for customizing the panel container
 */
@Composable
private fun SubtitledPanel(
    title: String,
    subtitle: String,
    backdrop: PanelBackdrop,
    weatherChip: WeatherChipUiState?,
    modifier: Modifier = Modifier,
) {
    val isPhoto = backdrop is PanelBackdrop.Photo
    val contentColor = backdrop.contentColor(onTheme = MaterialTheme.colorScheme.onPrimaryContainer)
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        // Background
        ContentSwap(targetState = backdrop, modifier = Modifier.fillMaxSize(), contentKey = { it is PanelBackdrop.Photo }) { current ->
            when (current) {
                is PanelBackdrop.Photo -> {
                    AsyncImage(
                        model = current.uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }

                is PanelBackdrop.SolidColor -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color(current.argb)),
                    )
                }

                PanelBackdrop.ThemeDefault -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        }

        // Content
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .background(if (isPhoto) Color.Black.copy(alpha = 0.6f) else Color.Transparent)
                    .padding(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, lineHeight = 42.sp),
                color = contentColor,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 26.sp),
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }

        // Weather chip overlay — quietly placed in the top-end corner so it grounds
        // the title without competing with it.
        Presence(value = weatherChip, modifier = Modifier.align(Alignment.TopEnd), axis = PresenceAxis.None) { chip ->
            WeatherChip(
                state = chip,
                modifier =
                    Modifier
                        .windowInsetsPadding(LocalWorkspacePlaybackInsets.current)
                        .padding(top = if (LocalRewindInStackCard.current) 16.dp else 56.dp, end = 16.dp),
            )
        }
    }
}

/**
 * A large statistic display panel for showcasing numerical data.
 *
 * Designed to highlight important metrics and achievements from the user's week.
 * Uses large typography and clear visual hierarchy to make statistics impactful.
 *
 * ## Visual Design:
 * - **Statistic Display**: Extra large typography for maximum impact
 * - **Units**: Smaller text paired with the main number
 * - **Context**: Title and description provide meaning to the statistic
 * - **Layout**: Vertically centered with optimal spacing
 *
 * ## Use Cases:
 * - Steps taken, distance traveled, places visited
 * - Time spent journaling, photos taken, memories captured
 * - Social interactions, new experiences, achievements
 *
 * @param title Contextual title for the statistic
 * @param statistic The numerical value to display prominently
 * @param units Units or label for the statistic (e.g., "steps", "miles", "photos")
 * @param description Additional context or interpretation of the statistic
 * @param backdrop Panel background styling (theme default, solid color, or photo)
 * @param modifier Modifier for customizing the panel container
 */
@Composable
private fun StatisticPanel(
    title: String,
    statistic: String,
    units: String,
    description: String,
    backdrop: PanelBackdrop,
    modifier: Modifier = Modifier,
) {
    val isPhoto = backdrop is PanelBackdrop.Photo
    val contentColor = backdrop.contentColor(onTheme = MaterialTheme.colorScheme.onPrimary)
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        // Background
        ContentSwap(targetState = backdrop, modifier = Modifier.fillMaxSize(), contentKey = { it is PanelBackdrop.Photo }) { current ->
            when (current) {
                is PanelBackdrop.Photo -> {
                    AsyncImage(
                        model = current.uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }

                is PanelBackdrop.SolidColor -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color(current.argb)),
                    )
                }

                PanelBackdrop.ThemeDefault -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        // Content
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier =
                Modifier
                    .padding(24.dp)
                    .background(
                        if (isPhoto) {
                            Color.Black.copy(alpha = 0.6f)
                        } else {
                            Color.Transparent
                        },
                    ).padding(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = contentColor,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Medium,
            )

            // Statistic display with visual emphasis
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(contentColor.copy(alpha = 0.1f))
                        .padding(24.dp),
            ) {
                Text(
                    text = statistic,
                    style = MaterialTheme.typography.displayLarge,
                    color = contentColor,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = units,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    color = contentColor,
                    textAlign = TextAlign.Center,
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 26.sp),
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}
