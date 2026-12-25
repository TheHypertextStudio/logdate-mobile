@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.media.grid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import app.logdate.ui.common.focusableWithRing
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.photo_grid_more
import org.jetbrains.compose.resources.stringResource

/**
 * One picture in a [PhotoGrid] or in [PhotoRows]: its corners, its video mark, and how it looks
 * picked, open or under a pointer. [MediaTile] fills it with a photo or video.
 *
 * A picked tile draws a little smaller, with rounder corners and a check, and keeps its place.
 *
 * @param modifier Its size, and anything that belongs outside its rounded corners.
 * @param action What tapping it does, such as `clickableButton` or `toggleable`, with what a screen
 *   reader says for it.
 * @param isUsed Whether it is already where the grid adds things to, such as on a canvas. It has a check like
 *   a picked tile, and keeps its size, because most of the grid can be in use at once.
 * @param isOpen Whether it is open beside the grid. It is outlined.
 * @param isEnabled Whether it can be tapped. It fades when it can't.
 * @param transition Follows the tile as it grows into its own page.
 */
@Composable
fun PhotoTile(
    modifier: Modifier = Modifier,
    action: Modifier = Modifier,
    isPicked: Boolean = false,
    isUsed: Boolean = false,
    isOpen: Boolean = false,
    isEnabled: Boolean = true,
    isVideo: Boolean = false,
    transition: Modifier = Modifier,
    picture: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (isHovered && isEnabled) HOVERED_SCALE else 1f, label = "PhotoTileHover")
    val picked by animateFloatAsState(if (isPicked) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "PhotoTilePicked")
    val visibility by animateFloatAsState(
        targetValue = if (isEnabled) 1f else DISABLED_ALPHA,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "PhotoTileEnabled",
    )
    val outline by animateFloatAsState(if (isOpen) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "PhotoTileOpen")
    val outlineColor = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            modifier
                .graphicsLayer {
                    val drawnScale = scale * lerp(1f, PICKED_SCALE, picked)
                    scaleX = drawnScale
                    scaleY = drawnScale
                }.then(transition)
                .graphicsLayer {
                    shape = RoundedCornerShape(lerp(PhotoCorner, PickedCorner, picked.coerceIn(0f, 1f)))
                    clip = true
                    alpha = visibility
                }.drawWithContent {
                    drawContent()
                    val width = OutlineWidth.toPx() * outline
                    if (width > 0f) {
                        drawRoundRect(
                            color = outlineColor,
                            topLeft = Offset(width / 2, width / 2),
                            size = Size(size.width - width, size.height - width),
                            cornerRadius = CornerRadius(PhotoCorner.toPx() - width / 2),
                            style = Stroke(width),
                        )
                    }
                }.hoverable(interactionSource)
                .focusableWithRing()
                .then(action),
    ) {
        picture()
        Presence(visible = isVideo, modifier = Modifier.align(Alignment.BottomEnd), axis = PresenceAxis.None) {
            Icon(
                painter = PlatformIcons.playCircle(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onMediaScrim,
                modifier = Modifier.padding(4.dp).size(20.dp),
            )
        }
        Presence(visible = isPicked || isUsed, modifier = Modifier.align(Alignment.TopStart), axis = PresenceAxis.None) {
            Icon(
                painter = PlatformIcons.check(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier =
                    Modifier
                        .padding(Spacing.sm)
                        .size(24.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(Spacing.xs),
            )
        }
    }
}

/**
 * A photo or video in a [PhotoGrid] or in [PhotoRows].
 *
 * Say what it is in [action] with [app.logdate.ui.media.mediaDescription], since the tile is what a
 * screen reader stops at.
 *
 * @param shorterSidePx How many pixels its shorter side has, from the grid.
 * @param isUsed Whether it is already where the grid adds things to.
 * @param hidden How many more photos there are than the grid shows. More than none covers the
 *   picture with the number.
 * @param transition Follows the tile as it grows into something larger.
 * @param preview Drawn in place of the file, in previews and tests.
 */
@Composable
fun MediaTile(
    mediaRef: String,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    action: Modifier = Modifier,
    shorterSidePx: Int? = null,
    isPicked: Boolean = false,
    isUsed: Boolean = false,
    isEnabled: Boolean = true,
    hidden: Int = 0,
    contentScale: ContentScale = ContentScale.Crop,
    transition: Modifier = Modifier,
    preview: Painter? = null,
) {
    PhotoTile(
        transition = transition,
        modifier = modifier,
        action = action,
        isPicked = isPicked,
        isUsed = isUsed,
        isEnabled = isEnabled,
        isVideo = isVideo && hidden == 0,
    ) {
        ContentSwap(targetState = preview, modifier = Modifier.fillMaxSize(), label = "MediaTilePicture") { painter ->
            if (painter != null) {
                Image(
                    painter = painter,
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                NoteMediaImage(
                    mediaRef = mediaRef,
                    kind = if (isVideo) NoteMediaKind.Video else NoteMediaKind.Photo,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                    compact = true,
                    showVideoBadge = false,
                    shorterSidePx = shorterSidePx,
                )
            }
        }
        Presence(value = hidden.takeIf { it > 0 }, modifier = Modifier.matchParentSize(), axis = PresenceAxis.None) { count ->
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.mediaScrim),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(Res.string.photo_grid_more, count),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onMediaScrim,
                    // The tile's own words say it, as the number alone says nothing.
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}

/** The corners of every photo in a grid. */
val PhotoCorner = 8.dp
private val PickedCorner = 16.dp
private val OutlineWidth = 4.dp
private const val HOVERED_SCALE = 1.05f
private const val PICKED_SCALE = 0.88f
private const val DISABLED_ALPHA = 0.38f
