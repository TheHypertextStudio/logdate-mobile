package app.logdate.feature.library.ui

import app.logdate.client.media.MediaSizeReader
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.media.MediaPixelSize
import app.logdate.feature.library.ui.arrange.HANDWRITTEN_PAGE_SHAPE
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * Knows the shape of every photo and video in the Library, so the grid can lay them out uncropped.
 *
 * Each file is opened once to read its size. The size is saved with the media index and never read
 * again. Media that is not in the index yet has nowhere to save it, so its size is kept until the
 * Library closes.
 */
internal class LibraryShapes(
    private val sizeReader: MediaSizeReader,
    private val indexedMediaRepository: IndexedMediaRepository,
) {
    /** Sizes read since the Library opened, by media reference. Null where the file can't be read. */
    private val readSizes = MutableStateFlow<Map<String, MediaPixelSize?>>(emptyMap())

    /**
     * The shape of each of [sources], by id, updated as more files are read. Newest ones come first.
     *
     * Waits a moment for the photos at the top, so the Library opens with them already in place
     * instead of moving them. A slow file never holds the Library back for longer than that.
     */
    fun observe(sources: List<LibraryMediaSource>): Flow<LibraryShapeLookup> =
        channelFlow {
            val unsaved = sources.filter { it.isPicture && it.savedSize() == null }
            val firstSeen = sources.take(FIRST_BATCH).filter { it.isPicture && it.savedSize() == null }.map { it.uri }
            launch { readAndSave(unsaved) }
            withTimeoutOrNull(FIRST_WAIT) { readSizes.first { read -> firstSeen.all(read::containsKey) } }
            readSizes.collect { read -> send(LibraryShapeLookup(read)) }
        }

    private suspend fun readAndSave(unsaved: List<LibraryMediaSource>) {
        val batches = listOf(unsaved.take(FIRST_BATCH)) + unsaved.drop(FIRST_BATCH).chunked(LATER_BATCH)
        batches.filter { it.isNotEmpty() }.forEach { batch ->
            val unread = batch.filterNot { it.uri in readSizes.value }
            if (unread.isNotEmpty()) readAll(unread)
            save(batch)
        }
    }

    /**
     * Reads the size of each of [sources] and shares them all at once, so the grid moves once.
     *
     * A change to the Library stops the reading. What was read by then is kept, or a Library that
     * keeps changing, as while it syncs, would open the same files over and over.
     */
    private suspend fun readAll(sources: List<LibraryMediaSource>) {
        val done = MutableStateFlow<List<Pair<String, MediaPixelSize?>>>(emptyList())
        try {
            coroutineScope {
                val turns = Semaphore(FILES_AT_ONCE)
                sources.forEach { source ->
                    launch {
                        turns.withPermit {
                            val size = sizeReader.readSize(source.uri, source.isVideo)
                            done.update { it + (source.uri to size) }
                        }
                    }
                }
            }
        } finally {
            readSizes.update { it + done.value }
        }
    }

    private suspend fun save(batch: List<LibraryMediaSource>) {
        val sizes =
            batch
                .mapNotNull { source -> source.indexedMedia?.let { media -> readSizes.value[source.uri]?.let { media.uid to it } } }
                .toMap()
        if (sizes.isEmpty()) return
        try {
            indexedMediaRepository.saveSizes(sizes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The shapes are known for now, and the files are read again next time.
            Napier.w("Couldn't save how large photos are", e)
        }
    }

    private companion object {
        /** About as many as fill the first screen of a large window with the smallest photos. */
        const val FIRST_BATCH = 60

        /** Each saved batch refreshes the Library, so later ones are larger. */
        const val LATER_BATCH = 500
        const val FILES_AT_ONCE = 4
        val FIRST_WAIT = 500.milliseconds
    }
}

/** Finds the shape of a photo or video among saved sizes and those [read] since the Library opened. */
internal class LibraryShapeLookup(
    private val read: Map<String, MediaPixelSize?>,
) {
    /** Width over height, or null when it is not known, or not known yet. */
    fun shapeOf(source: LibraryMediaSource): Float? =
        when {
            source.isAudio -> RECORDING_SHAPE
            source.isHandwriting -> HANDWRITTEN_PAGE_SHAPE
            source.canvas != null -> source.canvas.shape
            else -> (source.savedSize() ?: read[source.uri])?.let { it.widthPx.toFloat() / it.heightPx }
        }

    private companion object {
        /** Wide enough for a waveform to read as one. */
        const val RECORDING_SHAPE = 1.5f
    }
}

/** Width over height from the media index, or null when nobody has read it yet. */
internal fun LibraryMediaSource.savedShape(): Float? = savedSize()?.let { it.widthPx.toFloat() / it.heightPx }

/** Whether it is a photo or a video, whose file says how large it is. */
private val LibraryMediaSource.isPicture: Boolean get() = !isAudio && !isHandwriting && !isCanvas

private fun LibraryMediaSource.savedSize(): MediaPixelSize? {
    val (width, height) =
        when (val media = indexedMedia) {
            is IndexedMedia.Image -> media.widthPx to media.heightPx
            is IndexedMedia.Video -> media.widthPx to media.heightPx
            null -> return null
        }
    return if (width != null && height != null) MediaPixelSize(width, height) else null
}
