package app.logdate.ui.common

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class DroppedFilesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `a folder is the files inside it without the hidden ones`() {
        val trip = temporary.newFolder("trip")
        trip.resolve("day 1").mkdir()
        val beach = trip.resolve("day 1/beach.jpg").apply { createNewFile() }
        trip.resolve(".DS_Store").createNewFile()
        trip.resolve(".cache").mkdir()
        trip.resolve(".cache/small.jpg").createNewFile()
        val tickets = temporary.newFile("tickets.pdf")

        assertEquals(
            listOf(
                DroppedItem("image/jpeg", beach.toURI().toString(), text = null),
                DroppedItem("application/pdf", tickets.toURI().toString(), text = null),
            ),
            droppedFiles(listOf(trip, tickets)),
        )
    }
}
