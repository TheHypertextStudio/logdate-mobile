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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WbSunny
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.MilestoneBorderColors
import app.logdate.feature.rewind.ui.RewindOpenCallback
import app.logdate.feature.rewind.ui.RewindOpenRequest
import app.logdate.feature.rewind.ui.detail.panelAccentBackground
import app.logdate.feature.rewind.ui.detail.rewindAccentColor
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.overview.RewindSceneMemory
import app.logdate.feature.rewind.ui.rewindSceneBounds
import app.logdate.shared.model.WeatherCategory
import app.logdate.shared.model.WeatherContext
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.DeviceParallaxLayers
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.motion.rememberDeviceParallaxLayers
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import app.logdate.util.toReadableDateShort
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_open
import logdate.client.feature.rewind.generated.resources.weather_chip_temperature
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Selects up to three real memories from [rewind] for the overview card.
 * Returns an empty list when the week has no real media, quotes, or route,
 * so the card renders a clean editorial cover instead of fabricated placeholders.
 */
internal fun composePortalArtifacts(rewind: RewindPreviewUiState): List<PortalArtifact> {
    val seed = rewind.rewindId.hashCode()
    val rawMemories =
        rewind.memories.ifEmpty {
            listOfNotNull(
                rewind.heroImageUri?.let { RewindSceneMemory.Visual(it) },
                rewind.highlightedQuote?.takeIf(String::isNotBlank)?.let { RewindSceneMemory.Writing(it) },
            )
        }
    val visuals = rawMemories.filterIsInstance<RewindSceneMemory.Visual>()
    val writings = rawMemories.filterIsInstance<RewindSceneMemory.Writing>()
    val recordings = rawMemories.filterIsInstance<RewindSceneMemory.Recording>()
    val route =
        rewind.locationPath
            .takeIf { it.size >= 3 }
            ?.let { PortalArtifact.RouteCard(it, rewind.primaryLocation) }

    val artifacts = mutableListOf<PortalArtifact>()
    when {
        visuals.isNotEmpty() -> {
            artifacts += visuals.first().toPhotoPrint()
            writings.firstOrNull()?.let { artifacts += PortalArtifact.NoteCard(it.text) }
            recordings.firstOrNull()?.let { artifacts += PortalArtifact.VoiceCard(it.durationMs, it.transcript, seed) }
            if (artifacts.size < 3) visuals.getOrNull(1)?.let { artifacts += it.toPhotoPrint() }
            if (artifacts.size < 3) route?.let { artifacts += it }
        }

        route != null -> {
            artifacts += route
            writings.firstOrNull()?.let { artifacts += PortalArtifact.NoteCard(it.text) }
            recordings.firstOrNull()?.let { artifacts += PortalArtifact.VoiceCard(it.durationMs, it.transcript, seed) }
        }

        else -> {
            writings.take(2).forEach { artifacts += PortalArtifact.NoteCard(it.text) }
            recordings.firstOrNull()?.let { artifacts += PortalArtifact.VoiceCard(it.durationMs, it.transcript, seed) }
            if (artifacts.size < 3 && writings.size > 2) {
                artifacts += PortalArtifact.NoteCard(writings[2].text)
            }
        }
    }
    return artifacts.take(3)
}

private fun RewindSceneMemory.Visual.toPhotoPrint(): PortalArtifact.PhotoPrint =
    PortalArtifact.PhotoPrint(uri = uri, words = words, isVideo = isVideo)

/** A weekly memory portal: real layered memories over a quiet darkroom backdrop. */
@Composable
internal fun RewindWeekScene(
    rewind: RewindPreviewUiState,
    onOpenRewind: RewindOpenCallback,
    modifier: Modifier = Modifier,
) {
    val parallax = rememberDeviceParallaxLayers()
    val artifacts = remember(rewind) { composePortalArtifacts(rewind) }
    val density = LocalDensity.current
    val accent = rewindAccentColor(rewind.dominantActivity, rewind.rewindId.hashCode())
    val playLabel = stringResource(Res.string.rewind_open)
    val showYear = rewind.start.year != LocalToday.current.year || rewind.end.year != LocalToday.current.year
    val start = if (showYear) formatDateLocalized(rewind.start) else rewind.start.toReadableDateShort()
    val end = if (showYear) formatDateLocalized(rewind.end) else rewind.end.toReadableDateShort()
    val dateLabel = if (start == end) start else "$start – $end"

    BoxWithConstraints(modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
        val wide = maxWidth >= 600.dp && density.fontScale < 1.5f
        val compactHeight = maxHeight < 420.dp
        val inset =
            when {
                wide -> Spacing.xxl
                compactHeight -> Spacing.lg
                else -> Spacing.xl
            }
        val cardShape = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .fillMaxSize()
                .rewindSceneBounds(rewind.rewindId)
                .clip(cardShape)
                .background(panelAccentBackground(rewind.rewindId.hashCode()))
                .then(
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
            // Quiet diagonal highlight that moves with device tilt.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = with(density) { parallax.near.x * 8.dp.toPx() }
                        translationY = with(density) { parallax.near.y * 6.dp.toPx() }
                    }.background(
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent,
                                Color.White.copy(alpha = 0.03f),
                            ),
                        ),
                    ),
            )

            @StaticBranch(StaticBranchReason.LayoutStructure)
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(0.56f).fillMaxHeight().padding(inset)) {
                        PortalStage(artifacts, rewind, accent, dateLabel, parallax, wide = true)
                    }
                    Column(
                        Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .padding(start = Spacing.sm, end = inset, top = inset, bottom = inset),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start,
                    ) {
                        EditorialAnchorCopy(
                            dateLabel = dateLabel,
                            title = rewind.title,
                            subtitle = rewind.milestone?.summary,
                            playLabel = playLabel,
                            wide = !compactHeight,
                            compact = compactHeight,
                            onPlay = { onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period)) },
                        )
                    }
                }
            } else if (compactHeight) {
                Column(
                    Modifier.fillMaxSize().padding(inset),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        PortalStage(artifacts, rewind, accent, dateLabel, parallax, wide = false)
                    }
                    EditorialAnchorCopy(
                        dateLabel = dateLabel,
                        title = rewind.title,
                        subtitle = rewind.milestone?.summary,
                        playLabel = playLabel,
                        wide = false,
                        compact = true,
                        onPlay = { onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period)) },
                    )
                }
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(start = inset, end = inset, top = inset, bottom = 156.dp),
                ) {
                    PortalStage(artifacts, rewind, accent, dateLabel, parallax, wide = false)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))))
                        .padding(start = inset, end = inset, top = Spacing.xxxl, bottom = inset),
                ) {
                    EditorialAnchorCopy(
                        dateLabel = dateLabel,
                        title = rewind.title,
                        subtitle = rewind.milestone?.summary,
                        playLabel = playLabel,
                        wide = false,
                        compact = false,
                        onPlay = { onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period)) },
                    )
                }
            }

            Presence(
                visible = rewind.weatherContext != null || !rewind.primaryLocation.isNullOrBlank(),
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.lg),
                axis = PresenceAxis.None,
            ) {
                QuietContextPill(rewind.weatherContext, rewind.primaryLocation)
            }
        }
    }
}

@Composable
private fun PortalStage(
    artifacts: List<PortalArtifact>,
    rewind: RewindPreviewUiState,
    accent: Color,
    dateLabel: String,
    parallax: DeviceParallaxLayers,
    wide: Boolean,
) {
    ContentSwap(targetState = artifacts, contentKey = { it.isEmpty() }) { shown ->
        if (shown.isEmpty()) {
            EditorialCoverFallback(rewind.message, accent, wide)
        } else {
            PortalArtifactTabletop(shown, rewind, dateLabel, parallax, wide, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun EditorialCoverFallback(
    message: String,
    accent: Color,
    wide: Boolean,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = if (wide) Spacing.lg else Spacing.sm),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            Modifier
                .padding(bottom = Spacing.lg)
                .width(32.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(50))
                .background(accent.copy(alpha = 0.78f)),
        )
        Text(
            message,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal),
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuietContextPill(
    weather: WeatherContext?,
    location: String?,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.28f))
            .padding(horizontal = Spacing.md, vertical = 6.dp),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Presence(value = weather, axis = PresenceAxis.Horizontal) { ctx ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(weatherIcon(ctx.category), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(
                    stringResource(Res.string.weather_chip_temperature, ctx.avgTempCelsius.roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
        Presence(value = location?.takeIf { it.isNotBlank() }, axis = PresenceAxis.Horizontal) { place ->
            Text(
                place,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditorialAnchorCopy(
    dateLabel: String,
    title: String,
    subtitle: String?,
    playLabel: String,
    wide: Boolean,
    compact: Boolean,
    onPlay: () -> Unit,
) {
    val gap = if (compact) Spacing.xs else Spacing.sm
    Column(verticalArrangement = PresenceArrangement.spacedBy(gap)) {
        Text(
            dateLabel,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.80f),
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            title,
            style =
                when {
                    wide -> MaterialTheme.typography.displaySmall
                    compact -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.headlineSmall
                },
            color = Color.White,
            maxLines = if (wide) 3 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.headingText(),
        )
        Presence(value = subtitle?.takeIf { it.isNotBlank() && !compact }) { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalButton(
            onClick = onPlay,
            modifier = Modifier.padding(top = if (compact) 0.dp else Spacing.xs).height(40.dp),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = 0.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(PlatformIcons.play(), contentDescription = null, modifier = Modifier.size(16.dp))
                Text(playLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

internal data class ArtifactSlot(
    val width: Dp,
    val height: Dp,
    val offsetX: Dp,
    val offsetY: Dp,
    val rotation: Float,
    val depth: Float,
    val alpha: Float,
    val elevation: Dp,
)

internal fun slotForArtifact(
    artifact: PortalArtifact,
    depthIndex: Int,
    totalCount: Int,
    maxWidth: Dp,
    maxHeight: Dp,
    imageAspect: Float,
    direction: Float,
    wide: Boolean,
): ArtifactSlot {
    val usableW = maxWidth.coerceAtLeast(120.dp)
    val usableH = maxHeight.coerceAtLeast(120.dp)
    return if (depthIndex == 0) {
        frontArtifactSlot(artifact, totalCount > 1, usableW, usableH, imageAspect, direction, wide)
    } else {
        companionArtifactSlot(artifact, depthIndex, usableW, usableH, direction, wide)
    }
}

private fun Dp.bounded(
    min: Dp,
    max: Dp,
    limit: Dp,
): Dp {
    val hi = max.coerceAtMost(limit)
    return coerceIn(min.coerceAtMost(hi), hi)
}

private fun frontArtifactSlot(
    artifact: PortalArtifact,
    hasCompanions: Boolean,
    usableW: Dp,
    usableH: Dp,
    imageAspect: Float,
    direction: Float,
    wide: Boolean,
): ArtifactSlot {
    val (w, h) =
        when (artifact) {
            is PortalArtifact.PhotoPrint -> {
                val maxH = (usableH * 0.76f).coerceAtLeast(80.dp)
                val targetW =
                    (usableW * if (wide) 0.72f else 0.82f)
                        .coerceAtMost(usableH * imageAspect * 0.90f)
                        .coerceAtMost(360.dp)
                        .coerceAtMost(usableW)
                targetW to (targetW / imageAspect).coerceIn(160.dp.coerceAtMost(maxH), maxH)
            }

            is PortalArtifact.RouteCard -> {
                val targetW = (usableW * if (wide) 0.74f else 0.84f).coerceAtMost(360.dp).coerceAtMost(usableW)
                targetW to (targetW * 0.72f).coerceAtMost(usableH * 0.72f)
            }

            is PortalArtifact.VoiceCard -> {
                val targetW = (usableW * 0.86f).coerceAtMost(360.dp).coerceAtMost(usableW)
                targetW to usableH.coerceAtMost(136.dp)
            }

            is PortalArtifact.NoteCard -> {
                val maxH = (usableH * 0.66f).coerceAtLeast(80.dp)
                val targetW = (usableW * if (wide) 0.76f else 0.84f).coerceAtMost(360.dp).coerceAtMost(usableW)
                targetW to (targetW * 0.62f).coerceIn(144.dp.coerceAtMost(maxH), maxH)
            }
        }
    return ArtifactSlot(
        width = w,
        height = h,
        offsetX = 0.dp,
        offsetY = 0.dp,
        rotation = if (hasCompanions) -direction * 1.5f else 0f,
        depth = 1.0f,
        alpha = 1f,
        elevation = 12.dp,
    )
}

private fun companionArtifactSlot(
    artifact: PortalArtifact,
    depthIndex: Int,
    usableW: Dp,
    usableH: Dp,
    direction: Float,
    wide: Boolean,
): ArtifactSlot {
    val (w, h) =
        when (artifact) {
            is PortalArtifact.PhotoPrint -> {
                (usableW * 0.56f).bounded(136.dp, 220.dp, usableW) to
                    (usableH * 0.44f).bounded(120.dp, 180.dp, usableH)
            }

            is PortalArtifact.VoiceCard -> {
                (usableW * 0.76f).bounded(196.dp, 290.dp, usableW) to
                    92.dp.coerceAtMost(usableH)
            }

            is PortalArtifact.RouteCard -> {
                (usableW * 0.62f).bounded(160.dp, 240.dp, usableW) to
                    132.dp.coerceAtMost(usableH)
            }

            is PortalArtifact.NoteCard -> {
                (usableW * 0.72f).bounded(180.dp, 280.dp, usableW) to
                    (usableH * 0.40f).bounded(108.dp, 152.dp, usableH)
            }
        }
    val oxFactor = if (wide) 0.22f else 0.14f
    val oyFactor = if (wide) 0.30f else 0.28f
    val maxOX = ((usableW - w) / 2 - Spacing.xs).coerceAtLeast(0.dp)
    val maxOY = ((usableH - h) / 2 - Spacing.xs).coerceAtLeast(0.dp)
    val ox = (usableW * oxFactor * if (depthIndex == 1) -direction else direction).coerceIn(-maxOX, maxOX)
    val oy = (usableH * oyFactor * if (depthIndex == 1) 1f else -1f).coerceIn(-maxOY, maxOY)
    val rotation = if (depthIndex == 1) -direction * 4.5f else direction * 3.5f
    return ArtifactSlot(
        width = w,
        height = h,
        offsetX = ox,
        offsetY = oy,
        rotation = rotation,
        depth = if (depthIndex == 1) 0.60f else 0.35f,
        alpha = if (depthIndex == 1) 0.94f else 0.88f,
        elevation = if (depthIndex == 1) 6.dp else 4.dp,
    )
}

@Composable
private fun PortalArtifactTabletop(
    artifacts: List<PortalArtifact>,
    rewind: RewindPreviewUiState,
    dateLabel: String,
    parallax: DeviceParallaxLayers,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val firstPhoto = artifacts.firstOrNull() as? PortalArtifact.PhotoPrint
    var imageAspect by remember(firstPhoto?.uri) { mutableFloatStateOf(4f / 3f) }
    val density = LocalDensity.current
    val direction = if (rewind.rewindId.hashCode() and 1 == 0) 1f else -1f

    BoxWithConstraints(modifier) {
        val availW = maxWidth
        val availH = maxHeight
        // Short viewports keep only the lead artifact so companions never peek out as clipped text strips.
        val visibleArtifacts = if (availH < 200.dp) artifacts.take(1) else artifacts
        visibleArtifacts.indices.reversed().forEach { depthIndex ->
            val artifact = visibleArtifacts[depthIndex]
            val front = depthIndex == 0
            val slot = slotForArtifact(artifact, depthIndex, visibleArtifacts.size, availW, availH, imageAspect, direction, wide)
            val renderedW = slot.width.coerceAtMost(availW)
            val renderedH = slot.height.coerceAtMost(availH)
            val cornerShape = RoundedCornerShape(if (artifact is PortalArtifact.PhotoPrint) 16.dp else 20.dp)
            RewindPortalArtifactView(
                artifact = artifact,
                foreground = front,
                dateLabel = dateLabel,
                onImageAspect = { if (front && it.isFinite() && it > 0f) imageAspect = it },
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(renderedW, renderedH)
                        .graphicsLayer {
                            val offset = parallax.at(slot.depth)
                            val shift = if (front) 8.dp else 4.dp
                            translationX = with(density) { slot.offsetX.toPx() + offset.x * shift.toPx() }
                            translationY = with(density) { slot.offsetY.toPx() + offset.y * shift.toPx() }
                            rotationZ = slot.rotation
                            alpha = slot.alpha
                            if (front) {
                                rotationX = -offset.y * 2.5f
                                rotationY = offset.x * 2.5f
                                cameraDistance = 12f * density.density
                            }
                            shadowElevation = with(density) { slot.elevation.toPx() }
                            shape = cornerShape
                            clip = false
                        }.then(if (front) Modifier else Modifier.clearAndSetSemantics {}),
            )
        }
    }
}

private fun weatherIcon(category: WeatherCategory): ImageVector =
    when (category) {
        WeatherCategory.SUNNY -> Icons.Filled.WbSunny
        WeatherCategory.CLOUDY -> Icons.Filled.Cloud
        WeatherCategory.RAINY -> Icons.Filled.Grain
        WeatherCategory.SNOWY -> Icons.Filled.AcUnit
        WeatherCategory.MIXED -> Icons.Filled.Thermostat
    }

/** Deep, calm darkroom atmosphere tinted from the week's identity and blurred hero photo. */
@Composable
internal fun RewindSceneAtmosphere(
    rewind: RewindPreviewUiState?,
    parallax: DeviceParallaxLayers,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val density = LocalDensity.current
    val seed = rewind?.rewindId?.hashCode() ?: 0
    val base = panelAccentBackground(seed)
    val accent = rewindAccentColor(rewind?.dominantActivity, seed)
    val top = lerp(base, accent, 0.28f)
    val bottom = lerp(base, Color.Black, 0.24f)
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
                scaleX = 1.10f
                scaleY = 1.10f
                translationX = with(density) { far.x * 6.dp.toPx() }
                translationY = with(density) { far.y * 6.dp.toPx() }
            }.background(Brush.verticalGradient(listOf(top, base, bottom))),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.24f), Color.Transparent))),
        )
        Crossfade(targetState = uri, animationSpec = tween(if (reduceMotion) 0 else 280), label = "WeekAtmosphere") { image ->
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .blur(48.dp)
                            .graphicsLayer { alpha = 0.24f },
                )
            }
        }
    }
}
