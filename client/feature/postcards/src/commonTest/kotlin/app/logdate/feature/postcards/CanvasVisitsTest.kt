package app.logdate.feature.postcards

import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.logdate.client.repository.postcards.Postcard
import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.fakes.FakeCanvasGuideSettings
import app.logdate.feature.postcards.fakes.FakeCanvasMemories
import app.logdate.feature.postcards.fakes.FakePostcardRepository
import app.logdate.feature.postcards.fakes.FakeStickerRepository
import app.logdate.feature.postcards.memories.readDocument
import app.logdate.feature.postcards.navigation.PostcardEditorRoute
import app.logdate.feature.postcards.navigation.PostcardViewerRoute
import app.logdate.feature.postcards.navigation.postcardsEntries
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardViewerViewModel
import app.logdate.ui.navigation.hasViewModelsPerVisit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** A canvas opened again shows what was saved last, and leaving one never loses a change. */
@OptIn(ExperimentalCoroutinesApi::class)
class CanvasVisitsTest {
    private val stored = FakePostcardRepository()

    /** Storage that takes a moment to write, as a phone's does. */
    private val postcards =
        object : PostcardRepository by stored {
            override suspend fun createPostcard(postcard: Postcard) {
                delay(WRITE_TIME)
                stored.createPostcard(postcard)
            }

            override suspend fun updatePostcard(postcard: Postcard) {
                delay(WRITE_TIME)
                stored.updatePostcard(postcard)
            }
        }
    private val id = Uuid.random()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `each visit to a canvas starts from what is saved`() {
        val entries = entryProvider<NavKey> { postcardsEntries({}, {}, {}) }

        assertTrue(entries(PostcardEditorRoute(id)).hasViewModelsPerVisit())
        assertTrue(entries(PostcardViewerRoute(id)).hasViewModelsPerVisit())
    }

    @Test
    fun `a change is still saved when the editor goes away at once`() =
        runTest {
            val editor = editor()
            advanceUntilIdle()

            editor.addWords("Lake day", "#2E2B28", 0f, 0f)
            editor.saveNow()
            editor.viewModelScope.cancel()
            advanceUntilIdle()

            assertEquals(1, saved().elements.size)
        }

    @Test
    fun `a caption is still saved when the canvas is left at once`() =
        runTest {
            val editor = editor()
            advanceUntilIdle()
            editor.addWords("Lake day", "#2E2B28", 0f, 0f)
            advanceUntilIdle()
            val viewer = PostcardViewerViewModel(id, postcards, FakeStickerRepository(initial = emptyList()))

            viewer.setCaption("Mirror Lake")
            viewer.viewModelScope.cancel()
            advanceUntilIdle()

            assertEquals("Mirror Lake", saved().caption)
        }

    private fun editor() =
        CanvasEditorViewModel(
            target = PostcardEditorTarget(postcardId = id),
            postcardRepository = postcards,
            stickerRepository = FakeStickerRepository(initial = emptyList()),
            memories = FakeCanvasMemories(),
            guideSettings = FakeCanvasGuideSettings(),
            nameless = { "Untitled" },
        )

    private suspend fun saved() = checkNotNull(stored.getPostcard(id)?.readDocument())

    private companion object {
        const val WRITE_TIME = 50L
    }
}
