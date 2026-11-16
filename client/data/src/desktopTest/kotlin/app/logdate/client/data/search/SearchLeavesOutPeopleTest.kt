package app.logdate.client.data.search

import app.logdate.client.data.people.addTextEntry
import app.logdate.client.data.people.journalDay
import app.logdate.client.data.people.withJournalDatabase
import app.logdate.client.database.entities.people.PersonEntity
import app.logdate.client.repository.search.SearchContentType
import kotlinx.coroutines.flow.first
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/**
 * People is an unreleased feature that can be turned off while its directory stays stored. Search
 * feeds the search screen, the journal search fields and the assistant, so a person in the
 * directory must never come back from it.
 */
class SearchLeavesOutPeopleTest {
    @Test
    fun `a person in the directory is not a search result and the entries that name them still are`() =
        withJournalDatabase { database ->
            database.personDao().insert(
                PersonEntity(
                    id = Uuid.random(),
                    name = "Patel",
                    aliases = listOf("Doc"),
                    origin = "CONTACT_FULL",
                    created = journalDay,
                    lastUpdated = journalDay,
                ),
            )
            val entry = database.addTextEntry("Saw Patel about the results")
            val search = OfflineFirstSearchRepository(database.searchDao())

            val byName =
                listOf(
                    search.search("Patel"),
                    search.searchWithLimit("Patel", 10),
                    search.searchWithSnippets("Patel"),
                    search.searchRanked("Patel", 10),
                ).map { it.first() }
            val byAlias = search.searchWithLimit("Doc", 10).first()
            val inJournal = search.searchInJournal("Patel", Uuid.random(), 10).first()

            byName.forEach { results ->
                assertEquals(listOf(entry to SearchContentType.TEXT_NOTE), results.map { it.uid to it.contentType })
            }
            assertEquals(emptyList(), byAlias)
            assertEquals(emptyList(), inJournal)
        }
}
