package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.focusableWithRing
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import kotlinx.datetime.LocalDate
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_format_carousel
import logdate.client.feature.postcards.generated.resources.postcards_format_postcard
import logdate.client.feature.postcards.generated.resources.postcards_made_from_day
import logdate.client.feature.postcards.generated.resources.postcards_slide_count
import logdate.client.feature.postcards.generated.resources.postcards_year
import logdate.client.feature.postcards.generated.resources.postcards_year_offer
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/** The carousels and postcards made about [day]. Takes no room when there are none. */
@Composable
fun DayCanvases(
    day: LocalDate,
    onOpen: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DayCanvasesViewModel = koinViewModel(key = "day-canvases-$day", parameters = { parametersOf(day) }),
) {
    val shelf by viewModel.shelf.collectAsState()
    DayCanvasesContent(shelf, onOpen, modifier)
}

@Composable
internal fun DayCanvasesContent(
    shelf: CanvasShelf,
    onOpen: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    Presence(value = shelf.takeIf { it.canvases.isNotEmpty() }, modifier = modifier) { shown ->
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                stringResource(Res.string.postcards_made_from_day),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = Spacing.lg).headingText(),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                items(shown.canvases, key = { it.id.toString() }) { document ->
                    CanvasThumbnail(document, shown.stickerUris, Modifier.height(ShelfHeight), onClick = { onOpen(document.id) })
                }
            }
        }
    }
}

/**
 * One row in Rewind about [year]: makes a carousel with a photo from each month, or opens the one already made.
 * Takes no room when the year has too few photos.
 */
@Composable
fun YearCarouselCard(
    year: Int,
    onMake: () -> Unit,
    onOpen: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: YearCarouselViewModel = koinViewModel(key = "year-carousel-$year", parameters = { parametersOf(year) }),
) {
    val carousel by viewModel.carousel.collectAsState()
    YearCarouselCardContent(year, carousel, onMake, onOpen, modifier)
}

@Composable
internal fun YearCarouselCardContent(
    year: Int,
    carousel: YearCarousel,
    onMake: () -> Unit,
    onOpen: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    Presence(value = carousel.takeIf { it != YearCarousel.None }, modifier = modifier) { shown ->
        Surface(
            onClick = {
                when (shown) {
                    is YearCarousel.Made -> onOpen(shown.document.id)
                    else -> onMake()
                }
            },
            modifier = Modifier.fillMaxWidth().buttonRole(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.padding(Spacing.md),
                horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContentSwap(shown, contentKey = { it::class }) { state ->
                    when (state) {
                        is YearCarousel.Made -> CanvasThumbnail(state.document, state.stickerUris, Modifier.height(CardPictureHeight))
                        is YearCarousel.Offer -> MonthPictures(state.photos.takeLast(PICTURES_ON_CARD).map { it.mediaUri })
                        YearCarousel.None -> Unit
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.postcards_year, year), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text =
                            when (shown) {
                                is YearCarousel.Made -> slideCount(shown.document)
                                else -> stringResource(Res.string.postcards_year_offer)
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthPictures(uris: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.clip(MaterialTheme.shapes.small)) {
        uris.forEach { uri ->
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(32.dp).height(CardPictureHeight),
            )
        }
    }
}

/** The first slide of [document] as a small picture. */
@Composable
internal fun CanvasThumbnail(
    document: PostcardDocument,
    stickerUris: Map<Uuid, String>,
    modifier: Modifier = Modifier,
    /** True where the height is given and the width follows, as in a row. */
    matchHeightFirst: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val painter = rememberCanvasPainter()
    val images = rememberCanvasImages(document, stickerUris)
    val area = document.slideAreas(painter.contentArea(document)).first()
    val name = document.title.ifBlank { formatName(document.frame.format) }
    Box(
        modifier
            .aspectRatio((area.width / area.height).coerceIn(0.4f, 2f), matchHeightConstraintsFirst = matchHeightFirst)
            .clip(MaterialTheme.shapes.small)
            .then(if (onClick == null) Modifier else Modifier.focusableWithRing().clickableButton(onClick = onClick))
            .semantics { contentDescription = name }
            .drawBehind { with(painter) { drawDocument(document, area, images) } },
    )
}

@Composable
private fun formatName(format: CanvasFormat): String =
    stringResource(
        when (format) {
            CanvasFormat.POSTCARD -> Res.string.postcards_format_postcard
            CanvasFormat.CAROUSEL -> Res.string.postcards_format_carousel
        },
    )

@Composable
private fun slideCount(document: PostcardDocument): String =
    pluralStringResource(Res.plurals.postcards_slide_count, document.frame.imageCount, document.frame.imageCount)

private val ShelfHeight = 120.dp
private val CardPictureHeight = 56.dp
private const val PICTURES_ON_CARD = 3
