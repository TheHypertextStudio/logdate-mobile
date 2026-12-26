@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.detail

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.StopScreenShare
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.feature.library.ui.arrange.HandwrittenPage
import app.logdate.feature.library.ui.components.StickerTile
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.dateAndClockTime
import app.logdate.ui.common.headingText
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import kotlinx.datetime.LocalDate
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_close_details
import logdate.client.feature.library.generated.resources.library_appears_in
import logdate.client.feature.library.generated.resources.library_audio_output
import logdate.client.feature.library.generated.resources.library_details_title
import logdate.client.feature.library.generated.resources.library_external_display_audio
import logdate.client.feature.library.generated.resources.library_managed_by_android
import logdate.client.feature.library.generated.resources.library_metadata_camera
import logdate.client.feature.library.generated.resources.library_metadata_captured
import logdate.client.feature.library.generated.resources.library_metadata_location
import logdate.client.feature.library.generated.resources.library_metadata_made
import logdate.client.feature.library.generated.resources.library_metadata_type
import logdate.client.feature.library.generated.resources.library_metadata_type_handwriting
import logdate.client.feature.library.generated.resources.library_metadata_type_photo
import logdate.client.feature.library.generated.resources.library_metadata_type_sticker
import logdate.client.feature.library.generated.resources.library_metadata_type_video
import logdate.client.feature.library.generated.resources.library_stop_presenting
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What is known about an open photo, video or handwritten page. */
data class OpenMediaDetails(
    val isVideo: Boolean,
    val takenAt: Instant,
    val place: String? = null,
    val journals: List<JournalReference> = emptyList(),
    val exif: ExifDisplayData? = null,
    val isHandwriting: Boolean = false,
    val isSticker: Boolean = false,
)

/** Where an open photo or video leads. An action that is null is not offered. */
internal class OpenMediaActions(
    val onBack: () -> Unit,
    val onOpenJournal: (Uuid) -> Unit,
    val onOpenDay: ((LocalDate) -> Unit)?,
    val onShare: (() -> Unit)?,
    val onMakeSticker: (() -> Unit)?,
    val onFullScreen: (() -> Unit)?,
    val onPrint: (() -> Unit)? = null,
    val onOpenStickerSource: OpenStickerSource? = null,
)

/** The way from a sticker to the photo or video that it was cut from. */
internal class OpenStickerSource(
    val isVideo: Boolean,
    val open: () -> Unit,
)

/** Showing photos on another screen, such as a TV, and what controls it. */
internal class OpenMediaPresenter(
    val state: PresenterState = PresenterState(),
    val outputSelection: MediaDeviceSelectionUiState = defaultLibraryOutputSelection(),
    val onOutputDeviceSelected: (String) -> Unit = {},
    val onStart: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onPresentItem: (Int) -> Unit = {},
)

/** The details of an open photo or video, over the lower part of it. */
@Composable
internal fun MediaDetailsSheet(
    details: OpenMediaDetails,
    actions: OpenMediaActions,
    onClose: () -> Unit,
    respectsInsets: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.widthIn(max = DetailsMaxWidth).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0)),
        color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised),
    ) {
        MediaDetails(
            details,
            actions,
            modifier = if (respectsInsets) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier,
            onClose = onClose,
        )
    }
}

/**
 * When and where a photo or video was taken, with what camera, and the journals it is in.
 *
 * @param onClose shows a close button when these details can be put away.
 */
@Composable
internal fun MediaDetails(
    details: OpenMediaDetails,
    actions: OpenMediaActions,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg).testTag(OpenMediaTags.DETAILS),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.library_details_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).headingText(),
            )
            Presence(value = onClose, axis = PresenceAxis.Horizontal) {
                IconButton(onClick = it) { Icon(PlatformIcons.close(), stringResource(Res.string.cd_close_details)) }
            }
        }
        MetadataRow(
            icon = { Icon(PlatformIcons.calendar(), contentDescription = null) },
            label = stringResource(if (details.isSticker) Res.string.library_metadata_made else Res.string.library_metadata_captured),
            value = details.takenAt.dateAndClockTime(),
        )
        MetadataRow(
            icon = { Icon(details.typeIcon, contentDescription = null) },
            label = stringResource(Res.string.library_metadata_type),
            value = stringResource(details.typeName),
        )
        Presence(value = details.place) { name ->
            MetadataRow(
                icon = { Icon(PlatformIcons.location(), contentDescription = null) },
                label = stringResource(Res.string.library_metadata_location),
                value = name,
            )
        }
        Presence(value = details.exif?.summary()) { summary ->
            MetadataRow(
                icon = { Icon(PlatformIcons.camera(), contentDescription = null) },
                label = stringResource(Res.string.library_metadata_camera),
                value = summary,
            )
        }
        Presence(value = details.journals.takeIf { it.isNotEmpty() }) { shown ->
            AppearsInSection(journals = shown, onNavigateToJournal = actions.onOpenJournal)
        }
    }
}

private val OpenMediaDetails.typeIcon: ImageVector
    get() =
        when {
            isSticker -> Icons.Filled.ContentCut
            isHandwriting -> Icons.Filled.Draw
            isVideo -> Icons.Filled.Videocam
            else -> Icons.Filled.Image
        }

private val OpenMediaDetails.typeName: StringResource
    get() =
        when {
            isSticker -> Res.string.library_metadata_type_sticker
            isHandwriting -> Res.string.library_metadata_type_handwriting
            isVideo -> Res.string.library_metadata_type_video
            else -> Res.string.library_metadata_type_photo
        }

/** The camera, then its settings on a second line. Null when the file says neither. */
private fun ExifDisplayData.summary(): String? {
    val camera = listOfNotNull(cameraMake, cameraModel).joinToString(" ").ifEmpty { null }
    val settings =
        listOfNotNull(
            aperture?.let { "f/$it" },
            shutterSpeed,
            iso?.let { "ISO $it" },
            focalLength?.let { "${it}mm" },
        ).joinToString("\u2003").ifEmpty { null }
    return listOfNotNull(camera, settings).joinToString("\n").ifEmpty { null }
}

/** A date that opens its day in Timeline. Plain text where there is no Timeline to open. */
@Composable
internal fun DayLink(
    text: String,
    ink: Color,
    onClick: (() -> Unit)?,
    clickLabel: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .then(if (onClick == null) Modifier else Modifier.clickableButton(onClickLabel = clickLabel, onClick = onClick)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
        Presence(visible = onClick != null, axis = PresenceAxis.Horizontal) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        }
    }
}

/** Why the last thing asked of an open photo or video did not work, and what to do. */
@Composable
internal fun MediaProblem(words: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            words,
            Modifier.padding(Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** What controls the other screen while photos show on it. */
@Composable
internal fun PresentingControls(
    presenter: OpenMediaPresenter,
    showsAudio: Boolean,
) {
    Surface(color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
            Presence(visible = showsAudio) {
                ExternalDisplayAudioRouteControl(
                    outputSelection = presenter.outputSelection,
                    onOutputDeviceSelected = presenter.onOutputDeviceSelected,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FilledTonalButton(onClick = presenter.onStop, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.StopScreenShare, contentDescription = null)
                Spacer(Modifier.size(Spacing.sm))
                Text(stringResource(Res.string.library_stop_presenting))
            }
        }
    }
}

@Composable
internal fun PresenterNavigationStrip(
    items: List<PresenterMediaItem>,
    currentIndex: Int,
    onSelectItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val stripThumbPx = with(LocalDensity.current) { StripSelectedSize.roundToPx() }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = Spacing.md),
        ) {
            val thumbnailShape = RoundedCornerShape(6.dp)
            items.forEachIndexed { index, item ->
                item(key = item.uid) {
                    val isSelected = index == currentIndex
                    Box(
                        modifier =
                            Modifier
                                .size(if (isSelected) StripSelectedSize else StripUnselectedSize)
                                .clip(thumbnailShape)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            2.dp,
                                            MaterialTheme.colorScheme.primary,
                                            thumbnailShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                ).selectable(selected = isSelected, role = Role.Button) { onSelectItem(index) },
                    ) {
                        ContentSwap(targetState = item, contentKey = { it.isHandwriting to (it.sticker != null) }) { shown ->
                            if (shown.sticker != null) {
                                StickerTile(shown.sticker, item.description())
                            } else if (shown.isHandwriting) {
                                HandwrittenPage(item.uid, Modifier.fillMaxSize())
                            } else {
                                NoteMediaImage(
                                    mediaRef = item.uri,
                                    kind = if (item.isVideo) NoteMediaKind.Video else NoteMediaKind.Photo,
                                    contentDescription = item.description(),
                                    modifier = Modifier.fillMaxSize(),
                                    compact = true,
                                    showVideoBadge = false,
                                    shorterSidePx = stripThumbPx,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalDisplayAudioRouteControl(
    outputSelection: MediaDeviceSelectionUiState,
    onOutputDeviceSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = PresenceArrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.library_external_display_audio),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MediaDeviceSelector(
            selection = outputSelection,
            onDeviceSelected = onOutputDeviceSelected,
            label = stringResource(Res.string.library_audio_output),
            modifier = Modifier.fillMaxWidth(),
        )
        Presence(visible = !outputSelection.isSelectionControllable) {
            Text(
                text = stringResource(Res.string.library_managed_by_android),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun defaultLibraryOutputSelection(): MediaDeviceSelectionUiState = systemControlledSelection(MediaDeviceKind.AUDIO_OUTPUT)

@Composable
private fun AppearsInSection(
    journals: List<JournalReference>,
    onNavigateToJournal: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.library_appears_in),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.headingText(),
        )
        journals.forEach { journal ->
            TextButton(onClick = { onNavigateToJournal(journal.id) }) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Book,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(text = journal.title)
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(
    icon: @Composable () -> Unit,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

private val DetailsMaxWidth = 640.dp
private val StripSelectedSize = 56.dp
private val StripUnselectedSize = 48.dp
