package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PhotoSpread
import app.logdate.feature.postcards.model.paper
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.common.sliderValue
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_background_across
import logdate.client.feature.postcards.generated.resources.postcards_background_clear
import logdate.client.feature.postcards.generated.resources.postcards_background_color
import logdate.client.feature.postcards.generated.resources.postcards_background_draw
import logdate.client.feature.postcards.generated.resources.postcards_background_each
import logdate.client.feature.postcards.generated.resources.postcards_background_fade
import logdate.client.feature.postcards.generated.resources.postcards_background_photo
import logdate.client.feature.postcards.generated.resources.postcards_color_from_photos
import logdate.client.feature.postcards.generated.resources.postcards_color_mix
import logdate.client.feature.postcards.generated.resources.postcards_photo_color_number
import logdate.client.feature.postcards.generated.resources.postcards_photos_empty
import logdate.client.feature.postcards.generated.resources.postcards_tool_background
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** What a background is made of. */
internal enum class BackgroundKind {
    COLOR,
    PHOTO,
    DRAWING,
}

/** What the background panel changes. */
internal class BackgroundActions(
    val onBackground: (CanvasBackground) -> Unit,
    /** Changes it bit by bit while a slider moves, until [onLetGo]. */
    val onAdjust: (CanvasBackground) -> Unit,
    val onLetGo: () -> Unit,
    /** Turns drawing on the background on or off. */
    val onDrawing: (Boolean) -> Unit,
    val onClearDrawing: () -> Unit,
    val drawing: DrawingActions,
)

/**
 * Chooses what is behind everything: a plain color, a photo, or a drawing over either.
 *
 * @param photoColors colors out of the photos on the canvas, found before the panel opens so nothing moves in it after
 */
@Composable
internal fun BackgroundPanel(
    state: CanvasEditorState,
    photoColors: List<String>,
    actions: BackgroundActions,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = state.document.background
    var chosen by rememberSaveable {
        mutableStateOf(if (background is CanvasBackground.Photo) BackgroundKind.PHOTO else BackgroundKind.COLOR)
    }
    val kind = if (state.isDrawingOnBackground) BackgroundKind.DRAWING else chosen
    EditorPanelFrame(stringResource(Res.string.postcards_tool_background), onDone, modifier) {
        ConnectedChoice(
            options = BackgroundKind.entries,
            selected = kind,
            label = { stringResource(it.label) },
            onSelect = {
                if (it != BackgroundKind.DRAWING) chosen = it
                actions.onDrawing(it == BackgroundKind.DRAWING)
            },
        )
        ContentSwap(kind) { shown ->
            when (shown) {
                BackgroundKind.COLOR -> {
                    PaperColors(state, photoColors, actions)
                }

                BackgroundKind.PHOTO -> {
                    BackgroundPhotos(state, actions)
                }

                BackgroundKind.DRAWING -> {
                    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                        DrawingChoices(state, actions.drawing)
                        Presence(visible = state.document.backgroundDrawing.isNotEmpty()) {
                            TextButton(onClick = actions.onClearDrawing) { Text(stringResource(Res.string.postcards_background_clear)) }
                        }
                    }
                }
            }
        }
    }
}

private val BackgroundKind.label
    get() =
        when (this) {
            BackgroundKind.COLOR -> Res.string.postcards_background_color
            BackgroundKind.PHOTO -> Res.string.postcards_background_photo
            BackgroundKind.DRAWING -> Res.string.postcards_background_draw
        }

/** Paper colors, colors out of the photos on the canvas, and sliders for any other. */
@Composable
private fun PaperColors(
    state: CanvasEditorState,
    fromPhotos: List<String>,
    actions: BackgroundActions,
) {
    val selected = (state.document.background as? CanvasBackground.SolidColor)?.value
    var isMixing by rememberSaveable { mutableStateOf(false) }
    val onColor: (String) -> Unit = { actions.onBackground(CanvasBackground.SolidColor(it)) }
    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        ColorChoices(CanvasPalette.paper, selected, onColor)
        Presence(visible = fromPhotos.isNotEmpty()) {
            Column {
                PanelLabel(stringResource(Res.string.postcards_color_from_photos))
                ColorChoices(fromPhotos, selected, onColor, names = Res.string.postcards_photo_color_number)
            }
        }
        FilterChip(
            selected = isMixing,
            onClick = { isMixing = !isMixing },
            label = { Text(stringResource(Res.string.postcards_color_mix)) },
        )
        Presence(visible = isMixing) {
            ColorSliders(
                color = state.document.background.paper ?: CanvasPalette.paper.first(),
                onColor = { actions.onAdjust(CanvasBackground.SolidColor(it)) },
                onLetGo = actions.onLetGo,
            )
        }
    }
}

/** Every photo to pick from, how it covers a carousel, and how far it steps back behind what lies on it. */
@Composable
private fun BackgroundPhotos(
    state: CanvasEditorState,
    actions: BackgroundActions,
) {
    val background = state.document.background
    val current = background as? CanvasBackground.Photo
    val photos = remember(state.day, state.allPhotos) { (state.day?.photos.orEmpty() + state.allPhotos).distinctBy { it.mediaUri } }

    fun use(photo: MemoryPhoto) =
        actions.onBackground(
            CanvasBackground.Photo(
                mediaUri = photo.mediaUri,
                momentRef = photo.momentRef,
                altText = photo.altText,
                spread = current?.spread ?: PhotoSpread.EACH_SLIDE,
                paper = background.paper ?: CanvasPalette.paper.first(),
                fade = current?.fade ?: 0f,
            ),
        )

    Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
        ContentSwap(photos.isEmpty()) { isEmpty ->
            if (isEmpty) {
                PanelLabel(stringResource(Res.string.postcards_photos_empty))
            } else {
                PhotoRow(photos, current?.mediaUri, ::use)
            }
        }
        Presence(value = current) { photo ->
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Presence(visible = state.document.frame.format == CanvasFormat.CAROUSEL) {
                    ConnectedChoice(
                        options = PhotoSpread.entries,
                        selected = photo.spread,
                        label = {
                            stringResource(
                                when (it) {
                                    PhotoSpread.EACH_SLIDE -> Res.string.postcards_background_each
                                    PhotoSpread.ACROSS -> Res.string.postcards_background_across
                                },
                            )
                        },
                        onSelect = { actions.onBackground(photo.copy(spread = it)) },
                    )
                }
                Column {
                    val name = stringResource(Res.string.postcards_background_fade)
                    PanelLabel(name)
                    Slider(
                        state = rememberControlledSliderState(photo.fade),
                        onValueChange = { actions.onAdjust(photo.copy(fade = it)) },
                        onValueChangeFinished = actions.onLetGo,
                        modifier = Modifier.sliderValue(name, "${(photo.fade * 100).roundToInt()}%"),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoRow(
    photos: List<MemoryPhoto>,
    selectedUri: String?,
    onPhoto: (MemoryPhoto) -> Unit,
) {
    val side = 88.dp
    val sidePx = with(LocalDensity.current) { side.roundToPx() }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), contentPadding = PaddingValues(vertical = Spacing.xs)) {
        items(photos, key = { it.mediaUri }) { photo ->
            val isSelected = photo.mediaUri == selectedUri
            val name = photoName(photo)
            MediaTile(
                mediaRef = photo.mediaUri,
                isVideo = false,
                modifier = Modifier.size(side),
                action =
                    Modifier
                        .semantics {
                            contentDescription = name
                            role = Role.RadioButton
                            selected = isSelected
                        }.clickableButton { onPhoto(photo) },
                shorterSidePx = sidePx,
                isPicked = isSelected,
            )
        }
    }
}

@Composable
private fun PanelLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
