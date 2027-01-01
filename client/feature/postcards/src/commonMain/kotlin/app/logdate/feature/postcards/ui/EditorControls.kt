@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.focusableWithRing
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_add_slide
import logdate.client.feature.postcards.generated.resources.postcards_change_size
import logdate.client.feature.postcards.generated.resources.postcards_format_carousel
import logdate.client.feature.postcards.generated.resources.postcards_format_postcard
import logdate.client.feature.postcards.generated.resources.postcards_format_with_size
import logdate.client.feature.postcards.generated.resources.postcards_redo
import logdate.client.feature.postcards.generated.resources.postcards_size_free
import logdate.client.feature.postcards.generated.resources.postcards_slide_number
import logdate.client.feature.postcards.generated.resources.postcards_undo
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_preview
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** What the top bar does, wherever the window has room for it. */
internal class TopBarActions(
    val canUndo: Boolean,
    val canRedo: Boolean,
    /** Whether there is anything to preview or share. */
    val canShow: Boolean,
    val isSizeOpen: Boolean,
    val onBack: () -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onSize: () -> Unit,
    val onPreview: () -> Unit,
    val onShare: () -> Unit,
)

/**
 * Back, undo, redo, the size button, a preview of the finished images, and Share.
 *
 * @param hasBack false where the way back stands somewhere else
 * @param isOverCanvas the canvas is zoomed and reaches under the bar, which then has a ground of its own
 */
@Composable
internal fun EditorTopBar(
    frame: CanvasFrame,
    actions: TopBarActions,
    isOverCanvas: Boolean,
    modifier: Modifier = Modifier,
    hasBack: Boolean = true,
) {
    val ground by animateFloatAsState(if (isOverCanvas) GROUND_ALPHA else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())
    val groundColor = MaterialTheme.colorScheme.surfaceContainer
    val insets = WindowInsets.safeDrawing
    val ends =
        Modifier.drawBehind {
            // Reaches the window's edges, under the system bars and a cutout.
            val left = insets.getLeft(this, layoutDirection).toFloat()
            val top = insets.getTop(this).toFloat()
            val right = insets.getRight(this, layoutDirection)
            drawRect(groundColor, Offset(-left, -top), Size(size.width + left + right, size.height + top), alpha = ground)
        }
    BoxWithConstraints(modifier.then(ends)) {
        val isWide = maxWidth >= RoomForShareWord
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
        ) {
            Presence(visible = hasBack) {
                IconButton(onClick = actions.onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiRes.string.common_back))
                }
            }
            IconButton(onClick = actions.onUndo, enabled = actions.canUndo) {
                Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(Res.string.postcards_undo))
            }
            IconButton(onClick = actions.onRedo, enabled = actions.canRedo) {
                Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(Res.string.postcards_redo))
            }
            BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                val style = MaterialTheme.typography.labelLarge
                val label = frame.label()
                val labelWidth =
                    with(LocalDensity.current) {
                        rememberTextMeasurer()
                            .measure(label, style, maxLines = 1)
                            .size.width
                            .toDp()
                    }
                // With large text or little room, the size alone says more than a cut-off name.
                val shownLabel = if (labelWidth + SizeButtonChrome <= maxWidth) label else frame.shortLabel()
                val action = stringResource(Res.string.postcards_change_size)
                val palette = MaterialTheme.colorScheme
                FilledTonalButton(
                    onClick = actions.onSize,
                    shapes = ButtonDefaults.shapes(),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (actions.isSizeOpen) palette.secondaryContainer else palette.surfaceContainerHighest,
                            contentColor = if (actions.isSizeOpen) palette.onSecondaryContainer else palette.onSurface,
                        ),
                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                    modifier = Modifier.semantics { contentDescription = action },
                ) {
                    ContentSwap(shownLabel, Modifier.weight(1f, fill = false), Alignment.CenterEnd) {
                        Text(it, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, Modifier.padding(start = Spacing.xs).size(18.dp))
                }
            }
            PreviewButton(enabled = actions.canShow, onClick = actions.onPreview)
            ShareButton(isWide = isWide, enabled = actions.canShow, onClick = actions.onShare)
        }
    }
}

/** Share, as a word where the bar has room for one. */
@Composable
private fun ShareButton(
    isWide: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val name = stringResource(UiRes.string.common_share)
    ContentSwap(isWide, contentAlignment = Alignment.CenterEnd) { hasRoom ->
        if (hasRoom) {
            Button(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes()) { Text(name, maxLines = 1) }
        } else {
            FilledIconButton(onClick = onClick, enabled = enabled, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Share, name) }
        }
    }
}

/** Opens the finished images without anything around them. */
@Composable
internal fun PreviewButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = stringResource(UiRes.string.common_preview)
    IconTooltip(name, modifier) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(Icons.Outlined.Visibility, name) }
    }
}

/** What a frame is and its size, such as "Carousel 4:5". A free postcard is just "Postcard". */
@Composable
internal fun CanvasFrame.label(): String {
    val name = stringResource(format.label)
    val chosen = size ?: return name
    return stringResource(Res.string.postcards_format_with_size, name, "${chosen.width}:${chosen.height}")
}

@Composable
private fun CanvasFrame.shortLabel(): String = size?.let { "${it.width}:${it.height}" } ?: stringResource(Res.string.postcards_size_free)

internal val CanvasFormat.label
    get() =
        when (this) {
            CanvasFormat.POSTCARD -> Res.string.postcards_format_postcard
            CanvasFormat.CAROUSEL -> Res.string.postcards_format_carousel
        }

/**
 * Every slide as a small picture. Tapping one shows it. With [onAddSlide], the last item adds a slide.
 *
 * The pictures are as tall as the space given, up to [SlideStripHeights].
 *
 * @param count how many slides there are once [scene] is at rest
 * @param isReshaping whether the slides are changing shape. The pictures then sit side by side as they grow, without
 * gliding to their places as well.
 */
@Composable
internal fun SlideStrip(
    scene: CanvasScene,
    count: Int,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    onSlide: (Int) -> Unit,
    onAddSlide: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isReshaping: Boolean = false,
) {
    // Leaves the slide before it in view, so it is clear there is more to go back to.
    val first = (slide - 1).coerceAtLeast(0)
    val listState = rememberLazyListState(first)
    LaunchedEffect(first) { listState.animateScrollToItem(first) }
    val shape = scene.thumbnailShape
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val placement = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>().takeUnless { isReshaping }
    LazyRow(
        modifier.fillMaxWidth().height(SlideStripHeights.endInclusive),
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = LocalCoveredSides.current + PaddingValues(horizontal = Spacing.lg),
    ) {
        items(count, key = { it }) { index ->
            SlideThumbnail(scene, index, count, index == slide, painter, images, { onSlide(index) }) {
                animateItem(effects, placement, effects).fillMaxHeight().aspectRatio(shape, matchHeightConstraintsFirst = true)
            }
        }
        if (onAddSlide != null) {
            item(key = "add") {
                FilledTonalIconButton(
                    onClick = onAddSlide,
                    enabled = count < CanvasFrame.MAX_SLIDES,
                    shapes = IconButtonDefaults.shapes(shape = MaterialTheme.shapes.medium),
                    // Shaped like the slide it adds, and never narrower than a finger.
                    modifier =
                        Modifier
                            .animateItem(effects, placement, effects)
                            .fillMaxHeight()
                            .aspectRatio(shape.coerceAtLeast(0.75f), matchHeightConstraintsFirst = true),
                ) {
                    Icon(Icons.Filled.Add, stringResource(Res.string.postcards_add_slide))
                }
            }
        }
    }
}

/** Width divided by height of every small slide. The most extreme ones are cut a little, so they stay easy to tap. */
internal val CanvasScene.thumbnailShape: Float get() = slides.first().let { it.width / it.height }.coerceIn(0.4f, 2f)

/** One slide as a small picture to tap, outlined while it is the one in view. [size] says how big it is. */
@Composable
internal fun SlideThumbnail(
    scene: CanvasScene,
    index: Int,
    count: Int,
    isCurrent: Boolean,
    painter: CanvasPainter,
    images: CanvasImages,
    onClick: () -> Unit,
    size: Modifier.() -> Modifier,
) {
    val name = stringResource(Res.string.postcards_slide_number, index + 1, count)
    val accent = MaterialTheme.colorScheme.primary
    val outline by animateColorAsState(if (isCurrent) accent else accent.copy(alpha = 0f), MaterialTheme.motionScheme.defaultEffectsSpec())
    Box(
        Modifier
            .size()
            .staysAcrossScreens("Slide $index")
            .border(width = 2.dp, color = outline, shape = MaterialTheme.shapes.medium)
            .padding(3.dp)
            .clip(MaterialTheme.shapes.small)
            .focusableWithRing()
            .selectable(isCurrent, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = name }
            .drawBehind { scene.slide(index)?.let { drawScene(painter, scene, it, images) } },
    )
}

/** Labeled actions side by side, sharing the width. */
@Composable
internal fun EditorActionRow(
    actions: List<EditorAction>,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth()) {
        actions.forEach { action ->
            val contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (action.isEnabled) 1f else DISABLED_ALPHA)
            val container = MaterialTheme.colorScheme.secondaryContainer
            val chosen by animateFloatAsState(if (action.isSelected) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(MaterialTheme.shapes.large)
                    .focusableWithRing()
                    .clickableButton(enabled = action.isEnabled, onClick = action.onClick)
                    .semantics { selected = action.isSelected }
                    .padding(vertical = Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .drawBehind { drawRect(container, alpha = chosen) }
                        .padding(horizontal = Spacing.lg, vertical = 2.dp),
                ) {
                    Icon(action.icon, contentDescription = null, Modifier.size(24.dp), tint = contentColor)
                }
                Text(
                    action.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize =
                        TextAutoSize.StepBased(
                            minFontSize = SMALLEST_LABEL,
                            maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
                        ),
                )
            }
        }
    }
}

/** A choice between a few options, joined into one control. */
@Composable
internal fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            ToggleButton(
                checked = isSelected,
                onCheckedChange = { onSelect(option) },
                shapes =
                    ToggleButtonShapes(
                        shape =
                            RoundedCornerShape(
                                topStart = if (index == 0) 24.dp else 8.dp,
                                bottomStart = if (index == 0) 24.dp else 8.dp,
                                topEnd = if (index == options.lastIndex) 24.dp else 8.dp,
                                bottomEnd = if (index == options.lastIndex) 24.dp else 8.dp,
                            ),
                        pressedShape = ToggleButtonDefaults.pressedShape,
                        checkedShape = CircleShape,
                    ),
                modifier =
                    Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                        role = Role.RadioButton
                        this.selected = isSelected
                    },
            ) {
                @StaticBranch(StaticBranchReason.OptionalSlot)
                icon?.let { Icon(it(option), contentDescription = null, Modifier.padding(end = Spacing.sm).size(18.dp)) }
                Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Chips in a row that scrolls when it doesn't fit. */
@Composable
internal fun ScrollingRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** The size button's padding and arrow. */
private val RoomForShareWord = 480.dp
private val SizeButtonChrome = 52.dp

/** How short and how tall the strip of slides gets. */
internal val SlideStripHeights = 64.dp..128.dp
private val SMALLEST_LABEL = 9.sp
private const val GROUND_ALPHA = 0.92f
private const val DISABLED_ALPHA = 0.38f
