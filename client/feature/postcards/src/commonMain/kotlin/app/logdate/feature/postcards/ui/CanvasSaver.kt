package app.logdate.feature.postcards.ui

import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.memories.toPostcard
import io.github.aakira.napier.Napier
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

    private val saving = Mutex()

    /** Stores [current] after any save already running, then calls [onSaved]. It finishes even when the editor closes meanwhile. */
    suspend fun save(
        current: () -> CanvasEditorState,
        onSaved: () -> Unit,
    ): Result =
        withContext(NonCancellable) {
            saving.withLock { store(current()).also { if (it == Result.SAVED) onSaved() } }
        }

    private suspend fun store(state: CanvasEditorState): Result {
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
