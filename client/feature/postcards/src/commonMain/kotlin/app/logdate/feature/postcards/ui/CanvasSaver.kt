package app.logdate.feature.postcards.ui

import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.memories.toPostcard
import io.github.aakira.napier.Napier
import kotlin.coroutines.cancellation.CancellationException

/** Stores an editor's canvas. A canvas nobody put anything on is not kept. */
internal class CanvasSaver(
    private val postcardRepository: PostcardRepository,
    private val nameless: suspend () -> String,
) {
    enum class Result {
        SAVED,
        NOTHING_TO_SAVE,
        FAILED,
    }

    suspend fun save(state: CanvasEditorState): Result {
        if (!state.isReady || (!state.isSaved && state.document.isBlank)) return Result.NOTHING_TO_SAVE
        return try {
            val postcard = state.document.toPostcard { nameless() }
            if (state.isSaved) postcardRepository.updatePostcard(postcard) else postcardRepository.createPostcard(postcard)
            Result.SAVED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Could not save the canvas", e)
            Result.FAILED
        }
    }
}
