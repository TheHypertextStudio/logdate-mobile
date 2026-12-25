@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.rewind.ui.MilestoneBorderColors
import app.logdate.feature.rewind.ui.RewindOpenCallback
import app.logdate.feature.rewind.ui.RewindOpenRequest
import app.logdate.feature.rewind.ui.detail.rewindAccentColor
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.feature.rewind.ui.rewindSceneBounds
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.DeviceParallaxLayers
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.motion.rememberDeviceParallaxLayers
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.onMediaScrim
import app.logdate.util.formatDateLocalized
import app.logdate.util.toReadableDateShort
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_open
import org.jetbrains.compose.resources.stringResource

/** A weekly memory portal: real memory objects layered over an accent atmosphere, with the date and title anchored at the bottom. */
@Composable
internal fun RewindWeekScene(
    rewind: RewindPreviewUiState,
    onOpenRewind: RewindOpenCallback,
    modifier: Modifier = Modifier,
) {
    val parallax = rememberDeviceParallaxLayers()
    val memories =
        remember(rewind) {
            rewind.memories
                .ifEmpty {
                    listOfNotNull(
                        rewind.heroImageUri?.let { RewindSceneMemory.Visual(it) },
                        rewind.highlightedQuote?.takeIf(String::isNotBlank)?.let { RewindSceneMemory.Writing(it) },
                    )
                }.take(3)
        }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val playLabel = stringResource(Res.string.rewind_open)
    val showYear = rewind.start.year != LocalToday.current.year || rewind.end.year != LocalToday.current.year
    val start = if (showYear) formatDateLocalized(rewind.start) else rewind.start.toReadableDateShort()
    val end = if (showYear) formatDateLocalized(rewind.end) else rewind.end.toReadableDateShort()
    val dateLabel = if (start == end) start else "$start – $end"
    BoxWithConstraints(modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        val wide = maxWidth >= 700.dp && density.fontScale < 1.5f
        val inset = if (maxWidth < 400.dp) 20.dp else 28.dp
        val bottomInset = if (wide) inset + 68.dp else inset + 110.dp
        val cardShape = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .fillMaxSize()
                .rewindSceneBounds(rewind.rewindId)
                .clip(cardShape)
                .background(
                    lerp(scheme.surfaceContainerLow, scheme.secondaryContainer, .35f),
                ).then(
                    if (rewind.milestone != null) {
                        Modifier.border(
                            width = 2.dp,
                            brush = Brush.linearGradient(MilestoneBorderColors),
                            shape = cardShape,
                        )
                    } else {
                        Modifier
                    },
                ).clickableButton(onClickLabel = playLabel) {
                    onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period))
                },
        ) {
            RewindSceneAtmosphere(rewind, parallax, Modifier.fillMaxSize())
            // Specular sheen: a low-alpha white wash that drifts with the device's near layer, so the
            // rim catches the light as the portal tilts.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = with(density) { parallax.near.x * 10.dp.toPx() }
                        translationY = with(density) { parallax.near.y * 8.dp.toPx() }
                    }.background(
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = .14f),
                                Color.White.copy(alpha = .05f),
                                Color.Transparent,
                                Color.White.copy(alpha = .07f),
                            ),
                        ),
                    ),
            )
            RewindMemoryComposition(
                memories,
                rewind,
                dateLabel,
                parallax,
                Modifier
                    .fillMaxSize()
                    .padding(start = inset, end = inset, top = inset, bottom = bottomInset),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.22f to Color.Black.copy(alpha = .60f),
                            1f to Color.Black.copy(alpha = .80f),
                        ),
                    ).padding(start = inset, end = inset, top = 36.dp, bottom = inset),
            ) {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (wide) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = PresenceArrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                dateLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onMediaScrim,
                                maxLines = 2,
                            )
                            Text(
                                rewind.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onMediaScrim,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.headingText(),
                            )
                        }
                        RewindPlayButton(playLabel) { onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period)) }
                    }
                } else {
                    Column(verticalArrangement = PresenceArrangement.spacedBy(8.dp)) {
                        Text(
                            dateLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onMediaScrim,
                            maxLines = 2,
                        )
                        Text(
                            rewind.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onMediaScrim,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.headingText(),
                        )
                        RewindPlayButton(playLabel) { onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RewindPlayButton(
    label: String,
    onPlay: () -> Unit,
) {
    FilledTonalButton(
        onClick = onPlay,
        modifier = Modifier.height(36.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PlatformIcons.play(), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun RewindMemoryComposition(
    memories: List<RewindSceneMemory>,
    rewind: RewindPreviewUiState,
    dateLabel: String,
    parallax: DeviceParallaxLayers,
    modifier: Modifier = Modifier,
) {
    val primary = memories.firstOrNull()
    var imageAspect by remember((primary as? RewindSceneMemory.Visual)?.uri) { mutableFloatStateOf(4f / 3f) }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val writingStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 21.sp, lineHeight = 31.sp, fontWeight = FontWeight.Normal)
    BoxWithConstraints(modifier) {
        val availableHeight = maxHeight.coerceAtLeast(1.dp)
        val availableWidth = (maxWidth * if (maxWidth >= 700.dp) .72f else .9f).coerceAtMost(740.dp)
        val focusWidth =
            when (primary) {
                is RewindSceneMemory.Visual -> availableWidth.coerceAtMost(availableHeight * imageAspect)
                is RewindSceneMemory.Recording -> availableWidth.coerceAtMost(400.dp)
                else -> availableWidth.coerceAtMost(560.dp)
            }
        val focusHeight =
            when (primary) {
                is RewindSceneMemory.Visual -> {
                    focusWidth / imageAspect
                }

                is RewindSceneMemory.Recording -> {
                    availableHeight.coerceAtMost(180.dp)
                }

                is RewindSceneMemory.Writing -> {
                    val width = with(density) { (focusWidth - 56.dp).toPx().toInt().coerceAtLeast(1) }
                    val height =
                        textMeasurer
                            .measure(
                                primary.text,
                                style = writingStyle,
                                maxLines = 10,
                                constraints = Constraints(maxWidth = width),
                            ).size.height
                    (with(density) { height.toDp() } + 56.dp).coerceAtLeast(160.dp).coerceAtMost(availableHeight)
                }

                else -> {
                    availableHeight.coerceAtMost(220.dp)
                }
            }
        val direction = if (rewind.rewindId.hashCode() and 1 == 0) 1f else -1f
        memories.indices.reversed().forEach { depth ->
            val memory = memories[depth]
            val front = depth == 0
            val objectWidth = if (front) focusWidth else (focusWidth * .82f).coerceAtMost(430.dp)
            val objectHeight =
                if (front) {
                    focusHeight
                } else {
                    when (memory) {
                        is RewindSceneMemory.Recording -> 132.dp
                        is RewindSceneMemory.Visual -> objectWidth * .75f
                        is RewindSceneMemory.Writing -> (objectWidth * .6f).coerceAtMost(focusHeight * .9f)
                    }.coerceAtMost(availableHeight * .8f)
                }
            val opposite = if (depth == 1) -direction else direction
            val horizontalRoom = ((maxWidth - objectWidth) / 2 - 8.dp).coerceAtLeast(0.dp)
            val verticalRoom = ((availableHeight - objectHeight) / 2 - 8.dp).coerceAtLeast(0.dp)
            val x = if (front) 0.dp else (focusWidth * (.20f + depth * .05f)).coerceAtMost(horizontalRoom) * opposite
            val y = if (front) 0.dp else (focusHeight * (if (depth == 1) .12f else -.18f)).coerceIn(-verticalRoom, verticalRoom)
            val shape =
                RoundedCornerShape(
                    when (memory) {
                        is RewindSceneMemory.Visual -> 3.dp
                        is RewindSceneMemory.Writing -> 6.dp
                        is RewindSceneMemory.Recording -> 12.dp
                    },
                )
            RewindSceneObject(
                memory = memory,
                foreground = front,
                dateLabel = dateLabel,
                writingStyle = writingStyle,
                onImageAspect = { if (front && it.isFinite() && it > 0f) imageAspect = it },
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(objectWidth, objectHeight)
                        .graphicsLayer {
                            val offset = parallax.at(if (front) 1.0f else 0.45f)
                            val shift = if (front) 10.dp else 6.dp
                            translationX = with(density) { x.toPx() + offset.x * shift.toPx() }
                            translationY = with(density) { y.toPx() + offset.y * shift.toPx() }
                            rotationZ =
                                if (front) {
                                    0f
                                } else if (depth == 1) {
                                    opposite * 5.75f
                                } else {
                                    opposite * 4.5f
                                }
                            alpha =
                                if (front) {
                                    1f
                                } else if (depth == 1) {
                                    .78f
                                } else {
                                    .58f
                                }
                            if (front) {
                                rotationX = -offset.y * 3f
                                rotationY = offset.x * 3f
                                cameraDistance = 12f * density.density
                            }
                            shadowElevation = with(density) { (if (front) 18.dp else 6.dp).toPx() }
                            this.shape = shape
                            clip = true
                        }.then(
                            if (front) {
                                Modifier
                            } else {
                                Modifier.clearAndSetSemantics {}
                            },
                        ),
            )
        }
        Presence(visible = primary == null, modifier = Modifier.align(Alignment.Center), axis = PresenceAxis.None) {
            Text(
                rewind.message,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

/** The card atmosphere: a warm accent glow layered under the week's hero image, so text-only weeks still read as a tinted depth window. */
@Composable
internal fun RewindSceneAtmosphere(
    rewind: RewindPreviewUiState?,
    parallax: DeviceParallaxLayers,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion by rememberSystemReduceMotion()
    val density = LocalDensity.current
    val accent = rewindAccentColor(rewind?.dominantActivity, rewind?.rewindId?.hashCode() ?: 0)
    val dark = scheme.surface.luminance() < .3f
    val base =
        if (dark) {
            Brush.verticalGradient(
                listOf(accent.copy(alpha = .34f), scheme.surfaceContainerLow, scheme.surface),
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    accent.copy(alpha = .62f),
                    lerp(accent, scheme.surfaceContainerLow, .55f),
                    scheme.surfaceContainerLow,
                ),
            )
        }
    val uri =
        rewind
            ?.memories
            ?.filterIsInstance<RewindSceneMemory.Visual>()
            ?.firstOrNull()
            ?.uri
            ?: rewind?.takeIf { it.memories.isEmpty() }?.heroImageUri
    val far = parallax.at(0f)
    Box(
        modifier
            .graphicsLayer {
                scaleX = 1.12f
                scaleY = 1.12f
                translationX = with(density) { far.x * 8.dp.toPx() }
                translationY = with(density) { far.y * 8.dp.toPx() }
            }.background(base),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (dark) .38f else .46f), Color.Transparent),
                    ),
                ),
        )
        Crossfade(targetState = uri, animationSpec = tween(if (reduceMotion) 0 else 280), label = "WeekAtmosphere") { image ->
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier.fillMaxSize().blur(64.dp).graphicsLayer {
                            alpha = if (dark) .18f else .32f
                        },
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = .20f))),
                ),
        )
    }
}
