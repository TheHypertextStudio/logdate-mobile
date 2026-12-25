package app.logdate.feature.library.ui.arrange

import app.logdate.client.datastore.LogdatePreferencesDataSource
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException

/** The kinds of things the Library holds, in the order its menu lists them. */
enum class LibraryKind {
    Photo,
    Video,
    Recording,
    Handwriting,

    /** Postcards and carousels. */
    Canvas,

    Sticker,
}

/** What the Library is grouped by. */
enum class LibraryOrder {
    /** By month, newest first. */
    Date,

    /** By place, the one with the most in it first. */
    Place,
}

/**
 * How the person has arranged the Library: the order, and the one kind they are looking at.
 *
 * The grid and the open photo beside it share this, so moving to the next photo follows the grid. The
 * order is kept on this device. The kind is not, so the Library opens with everything in it.
 */
class LibraryArrangement(
    private val preferences: LogdatePreferencesDataSource,
) {
    private val chosenKind = MutableStateFlow<LibraryKind?>(null)
    private val chosenOrder = MutableStateFlow<LibraryOrder?>(null)

    /** The only kind to show, or null for everything. */
    val kind: StateFlow<LibraryKind?> = chosenKind.asStateFlow()

    /** The chosen order, from the last time the app ran when it was not chosen since. */
    val order: Flow<LibraryOrder> =
        flow {
            if (chosenOrder.value == null) chosenOrder.compareAndSet(null, savedOrder())
            emitAll(chosenOrder.filterNotNull())
        }

    fun show(kind: LibraryKind?) {
        chosenKind.value = kind
    }

    suspend fun arrangeBy(order: LibraryOrder) {
        chosenOrder.value = order
        try {
            preferences.setLibraryOrder(order.name)
        } catch (e: IOException) {
            Napier.w("Couldn't save the Library's order", e)
        }
    }

    private suspend fun savedOrder(): LibraryOrder {
        val saved =
            preferences
                .observeLibraryOrder()
                .catch { e ->
                    Napier.w("Couldn't read the Library's order", e)
                    emit(null)
                }.first()
        return LibraryOrder.entries.firstOrNull { it.name == saved } ?: LibraryOrder.Date
    }
}
