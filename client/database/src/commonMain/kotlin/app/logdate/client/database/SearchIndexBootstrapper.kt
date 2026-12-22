package app.logdate.client.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import io.github.aakira.napier.Napier

/**
 * Prepares the runtime-managed search index when the database opens: its tables and the triggers
 * that index every later write. Filling the index from existing content can take seconds on a
 * large journal, so it runs later through [app.logdate.client.database.dao.SearchDao.rebuildIfNeeded]
 * instead of holding up the first query.
 *
 * The searchable text lives in `search_documents`, an ordinary table indexed by the id of the entry
 * each row came from. `entries_fts` holds only the word index over it. FTS5 cannot look up a row by
 * an unindexed column, so without that table every edit would read the whole index to find the row
 * to replace.
 */
internal object SearchIndexBootstrapper {
    private const val METADATA_TABLE = "search_index_metadata"

    fun bootstrap(connection: SQLiteConnection) {
        createMetadataTable(connection)

        if (!createIndexTables(connection)) {
            // FTS5 unavailable on this SQLite build (typically the framework SQLite used by
            // the in-memory recovery fallback). Skip the rest of search bootstrap so the app
            // can continue running without crashing — search will be disabled until recovery.
            Napier.w("SearchIndexBootstrapper: FTS5 unavailable; search index disabled")
            return
        }
        createVocabularyTable(connection)
        replaceOutdatedTriggers(connection)
    }

    private fun createMetadataTable(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $METADATA_TABLE (
                id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1),
                schemaVersion INTEGER NOT NULL,
                generation INTEGER NOT NULL DEFAULT 0,
                lastRebuiltAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        // Older databases were created before the generation column existed. Add it only when
        // missing — checking via PRAGMA avoids the noisy "duplicate column" SQLite log that
        // a blind ALTER + runCatching would otherwise emit.
        if (!hasColumn(connection, METADATA_TABLE, "generation")) {
            connection.execSQL(
                """
                ALTER TABLE $METADATA_TABLE
                ADD COLUMN generation INTEGER NOT NULL DEFAULT 0
                """.trimIndent(),
            )
        }
        connection.execSQL(
            """
            INSERT INTO $METADATA_TABLE(id, schemaVersion, generation, lastRebuiltAt)
            SELECT 1, 0, 0, 0
            WHERE NOT EXISTS(SELECT 1 FROM $METADATA_TABLE WHERE id = 1)
            """.trimIndent(),
        )
    }

    /**
     * Creates the search tables, replacing an index built with another definition. A replaced index
     * starts empty and is refilled by the next rebuild.
     *
     * Returns false if FTS5 is unavailable on this SQLite build (e.g. the in-memory recovery
     * fallback running on framework SQLite).
     */
    private fun createIndexTables(connection: SQLiteConnection): Boolean {
        if (storedDefinitions(connection, type = "table")["entries_fts"] == CREATE_INDEX_SQL) return true
        return runCatching {
            // The old triggers write to the old index, so they cannot outlive it.
            searchIndexTriggers.keys.forEach { name -> connection.execSQL("DROP TRIGGER IF EXISTS $name") }
            connection.execSQL("DROP TABLE IF EXISTS entries_fts_vocab")
            connection.execSQL("DROP TABLE IF EXISTS entries_fts")
            connection.execSQL("DROP TABLE IF EXISTS search_documents")
            connection.execSQL(CREATE_DOCUMENTS_SQL)
            connection.execSQL(CREATE_DOCUMENTS_INDEX_SQL)
            connection.execSQL(CREATE_INDEX_SQL)
        }.onFailure { error ->
            Napier.w("SearchIndexBootstrapper: failed to create FTS5 table", error)
            connection.execSQL("DROP TABLE IF EXISTS search_documents")
        }.isSuccess
    }

    private fun hasColumn(
        connection: SQLiteConnection,
        tableName: String,
        columnName: String,
    ): Boolean =
        connection.prepare("PRAGMA table_info($tableName)").use { stmt ->
            while (stmt.step()) {
                if (stmt.getText(1) == columnName) return true
            }
            false
        }

    private fun createVocabularyTable(connection: SQLiteConnection) {
        runCatching {
            connection.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts_vocab
                USING fts5vocab(entries_fts, 'row')
                """.trimIndent(),
            )
        }
    }

    /**
     * Recreates every trigger whose stored definition differs from the one in the code. Comparing
     * the text, not a version number, also repairs triggers that a migration dropped with their
     * table or recreated in an older form.
     */
    private fun replaceOutdatedTriggers(connection: SQLiteConnection) {
        val stored = storedDefinitions(connection, type = "trigger")
        searchIndexTriggers
            .filter { (name, definition) -> stored[name] != definition }
            .forEach { (name, definition) ->
                connection.execSQL("DROP TRIGGER IF EXISTS $name")
                connection.execSQL(definition)
            }
    }

    /** The SQL that SQLite keeps for each table or trigger, by name. */
    private fun storedDefinitions(
        connection: SQLiteConnection,
        type: String,
    ): Map<String, String> =
        connection.prepare("SELECT name, sql FROM sqlite_master WHERE type = ? AND sql IS NOT NULL").use { stmt ->
            stmt.bindText(1, type)
            buildMap {
                while (stmt.step()) put(stmt.getText(0), stmt.getText(1))
            }
        }

    private val searchIndexTriggers: Map<String, String> =
        (searchDocumentTriggers + searchIndexContentTriggers + searchIndexContextTriggers)
            .associateBy { definition -> definition.removePrefix("CREATE TRIGGER ").substringBefore('\n') }
}
