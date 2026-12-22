package app.logdate.feature.editor.ui.drop

import app.logdate.ui.common.DroppedItem
import app.logdate.ui.common.DroppedItems
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a new entry starts with after a drop on New entry. */
@OptIn(ExperimentalCoroutinesApi::class)
class NewEntryDropViewModelTest {
    private var copy: suspend (String) -> String = { "logdate-media:" + it.substringAfterLast('/') }
    private val viewModel = NewEntryDropViewModel { copy(it) }
    private var released = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `photos and text start the entry together`() {
        assertTrue(drop(photo("a"), photo("b"), photo("a"), text("Low tide")))
        assertEquals(NewEntryDrop(listOf("logdate-media:a", "logdate-media:b"), "Low tide"), viewModel.uiState.value.ready)
        assertEquals(1, released)
    }

    @Test
    fun `a file an entry can't hold is left out and explained`() {
        drop(photo("a"), pdf)
        assertEquals(NewEntryDrop(listOf("logdate-media:a"), problem = MediaImportProblem.Unsupported), viewModel.uiState.value.ready)
    }

    @Test
    fun `nothing to start with still explains why`() {
        copy = { error("The other app closed") }
        drop(photo("a"))
        val ready = viewModel.uiState.value.ready
        assertEquals(NewEntryDrop(problem = MediaImportProblem.Unreadable), ready)
        assertEquals(false, ready?.hasContent)
    }

    @Test
    fun `files are let go only after they are copied and a second drop is refused until then`() {
        val copying = CompletableDeferred<Unit>()
        copy = { uri ->
            copying.await()
            uri
        }
        assertTrue(drop(photo("a")))
        assertTrue(viewModel.uiState.value.isPreparing)
        assertEquals(0, released)
        assertFalse(drop(photo("b")))
        assertEquals(1, released)

        copying.complete(Unit)
        assertFalse(viewModel.uiState.value.isPreparing)
        assertEquals(2, released)
        assertEquals(
            listOf("content://chat/a"),
            viewModel.uiState.value.ready
                ?.attachments,
        )
    }

    private fun drop(vararg items: DroppedItem) = viewModel.take(DroppedItems(items.toList()) { released++ })

    private fun photo(name: String) = DroppedItem("image/jpeg", "content://chat/$name", text = null)

    private fun text(words: String) = DroppedItem("text/plain", uri = null, text = words)

    private val pdf = DroppedItem("application/pdf", "content://chat/tickets.pdf", text = null)
}
