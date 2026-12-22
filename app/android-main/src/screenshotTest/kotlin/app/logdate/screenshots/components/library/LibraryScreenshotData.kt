package app.logdate.screenshots.components.library

import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryMenuState
import app.logdate.feature.library.ui.detail.ExifDisplayData
import app.logdate.feature.library.ui.detail.JournalReference
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.PresenterMediaItem
import app.logdate.feature.library.ui.detail.PresenterState
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PostcardDocument
import kotlinx.datetime.YearMonth
import kotlin.time.Instant
import kotlin.uuid.Uuid

object LibraryScreenshotData {
    private val march2026 = Instant.fromEpochMilliseconds(1_741_000_000_000L)

    /** Portrait, landscape, square, wide video. */
    private val shapes = listOf(0.75f, 1.33f, 1f, 1.78f)

    private val sampleItems =
        (1..9).map { index ->
            LibraryMediaItem(
                uid = Uuid.parse("00000000-0000-0000-0000-${index.toString().padStart(12, '0')}"),
                uri = "content://media/external/images/media/$index",
                isVideo = index == 3 || index == 7,
                timestamp = march2026,
                shape = shapes[index % shapes.size],
            )
        }

    val gridContent =
        LibraryUiState.Content(
            groups =
                listOf(
                    LibraryGridGroup(month = YearMonth(2026, 3), items = sampleItems.take(6)),
                    LibraryGridGroup(month = YearMonth(2026, 2), items = sampleItems.drop(6)),
                ),
            totalCount = sampleItems.size,
        )

    /** A carousel and a postcard among the photos. */
    val gridWithPostcards =
        LibraryUiState.Content(
            groups =
                listOf(
                    LibraryGridGroup(
                        month = YearMonth(2026, 3),
                        items =
                            listOf(
                                sampleItems[0],
                                canvas(201, "A week of small walks", CanvasFrame.carousel(CanvasSize.PORTRAIT)),
                                sampleItems[1],
                                canvas(202, "Wish you were here", CanvasFrame()),
                                sampleItems[3],
                            ),
                    ),
                ),
            totalCount = 5,
            menus = LibraryMenuState(kinds = listOf(LibraryKind.Photo, LibraryKind.Canvas)),
        )

    private fun canvas(
        number: Int,
        words: String,
        frame: CanvasFrame,
    ): LibraryMediaItem {
        val text =
            CanvasElement.Text(
                id = Uuid.parse("00000000-0000-0000-0001-000000000$number"),
                content = words,
                fontFamily = "",
                color = "#26231F",
                fontSize = 36f,
                transform = ElementTransform(x = 40f, y = 160f),
            )
        val cover =
            CanvasCover(
                PostcardDocument(
                    id = Uuid.parse("00000000-0000-0000-0000-000000000$number"),
                    title = "",
                    createdAt = march2026,
                    modifiedAt = march2026,
                    frame = frame,
                    background = CanvasBackground.SolidColor("#F4EEE3"),
                    elements = listOf(text),
                ),
                stickerUris = emptyMap(),
            )
        return LibraryMediaItem(cover.id, uri = "", isVideo = false, timestamp = march2026, shape = cover.shape, canvas = cover)
    }

    val audioGridContent =
        LibraryUiState.Content(
            groups =
                listOf(
                    LibraryGridGroup(
                        month = YearMonth(2026, 3),
                        items =
                            listOf(
                                LibraryMediaItem(
                                    uid = Uuid.parse("00000000-0000-0000-0000-000000000110"),
                                    uri = "file:///recording.m4a",
                                    isVideo = false,
                                    isAudio = true,
                                    durationMs = 12_500,
                                    timestamp = march2026,
                                ),
                            ),
                    ),
                ),
            totalCount = 1,
        )

    val imageDetail =
        MediaDetailUiState.ImageContent(
            mediaId = Uuid.parse("00000000-0000-0000-0000-000000000101"),
            mediaRef = "content://media/external/images/media/1",
            createdAt = march2026,
            location = null,
            locationDisplayName = "San Francisco, CA",
            journals =
                listOf(
                    JournalReference(
                        id = Uuid.parse("00000000-0000-0000-0000-000000000102"),
                        title = "Trip to California",
                    ),
                ),
            exif =
                ExifDisplayData(
                    cameraMake = "Google",
                    cameraModel = "Pixel 9 Pro",
                    aperture = 1.68,
                    iso = 58,
                    focalLength = 6.9,
                    shutterSpeed = "1/120",
                ),
        )

    val videoDetail =
        MediaDetailUiState.VideoContent(
            mediaId = Uuid.parse("00000000-0000-0000-0000-000000000103"),
            mediaRef = "content://media/external/video/media/3",
            createdAt = march2026,
            location = null,
            locationDisplayName = "San Francisco, CA",
            journals =
                listOf(
                    JournalReference(
                        id = Uuid.parse("00000000-0000-0000-0000-000000000102"),
                        title = "Trip to California",
                    ),
                ),
        )

    val audioDetail =
        MediaDetailUiState.AudioContent(
            mediaId = Uuid.parse("00000000-0000-0000-0000-000000000110"),
            mediaRef = "file:///recording.m4a",
            durationMs = 12_500,
            createdAt = march2026,
            location = null,
            locationDisplayName = "San Francisco, CA",
            journals =
                listOf(
                    JournalReference(
                        id = Uuid.parse("00000000-0000-0000-0000-000000000102"),
                        title = "Trip to California",
                    ),
                ),
        )

    val presenterActive =
        PresenterState(
            isExternalDisplayAvailable = true,
            isPresenting = true,
            currentIndex = 2,
            totalItems = sampleItems.size,
            mediaItems =
                sampleItems.map { item ->
                    PresenterMediaItem(
                        uid = item.uid,
                        uri = item.uri,
                        isVideo = item.isVideo,
                    )
                },
        )
}
