package app.logdate.feature.postcards.memories

import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.model.PostcardDocument
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

/** Finds the carousels and postcards made so far, all of them or for a day or a year, newest first. */
class FinishedCanvases(
    private val postcards: PostcardRepository,
) {
    fun observeAll(): Flow<List<PostcardDocument>> = observe { true }

    fun observeDay(day: LocalDate): Flow<List<PostcardDocument>> = observe { it.day == day }

    fun observeYear(year: Int): Flow<List<PostcardDocument>> = observe { it.year == year }

    private fun observe(belongs: (PostcardDocument) -> Boolean): Flow<List<PostcardDocument>> =
        postcards.observeAllPostcards().map { all -> all.mapNotNull { it.readDocument() }.filter(belongs) }
}

/** The canvas stored in this Postcard, or null when it can't be read, for example because a newer version made it. */
internal fun Postcard.readDocument(): PostcardDocument? =
    try {
        PostcardDocument.json.decodeFromString(PostcardDocument.serializer(), documentJson)
    } catch (e: IllegalArgumentException) {
        Napier.e("Could not read the canvas $id", e)
        null
    }

/** This canvas as it is stored, marked as changed now. [nameless] is the name Search shows when it has no title. */
internal inline fun PostcardDocument.toPostcard(nameless: () -> String): Postcard {
    val document = copy(version = PostcardDocument.CURRENT_VERSION, modifiedAt = Clock.System.now())
    return Postcard(
        id = id,
        title = title.ifEmpty(nameless),
        createdAt = createdAt,
        modifiedAt = document.modifiedAt,
        sourceMomentRef = sourceMomentRef,
        documentJson = PostcardDocument.json.encodeToString(PostcardDocument.serializer(), document),
    )
}

/** This canvas with [caption] in place of the one it had, or null when that changes nothing or a newer version made it. */
internal fun Postcard.withCaption(caption: String): Postcard? =
    readDocument()
        ?.takeIf { it.caption != caption && it.version <= PostcardDocument.CURRENT_VERSION }
        ?.copy(caption = caption)
        ?.toPostcard { title }
