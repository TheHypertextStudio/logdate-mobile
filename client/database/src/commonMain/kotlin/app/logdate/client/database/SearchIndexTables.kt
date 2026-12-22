package app.logdate.client.database

/**
 * The text of everything searchable, one row per entry and kind of content. A note can have several
 * rows of one kind, such as the sounds heard in a recording.
 */
internal const val CREATE_DOCUMENTS_SQL =
    "CREATE TABLE search_documents (" +
        "id INTEGER PRIMARY KEY, " +
        "uid TEXT NOT NULL, " +
        "content TEXT NOT NULL, " +
        "created INTEGER NOT NULL, " +
        "contentType TEXT NOT NULL)"

/** Finds the rows an edit or a deletion replaces without reading the others. */
internal const val CREATE_DOCUMENTS_INDEX_SQL =
    "CREATE INDEX index_search_documents_uid_contentType ON search_documents(uid, contentType)"

/**
 * The word index. It stores no text of its own: `content` names the table it reads rows from, and
 * [searchDocumentTriggers] keep the two in step.
 *
 * SQLite stores this text as written, and [SearchIndexBootstrapper] compares it on every open. Any
 * edit rebuilds the index on people's devices.
 */
internal const val CREATE_INDEX_SQL =
    "CREATE VIRTUAL TABLE entries_fts USING fts5(" +
        "uid UNINDEXED, " +
        "content, " +
        "created UNINDEXED, " +
        "contentType UNINDEXED, " +
        "content = 'search_documents', " +
        "content_rowid = 'id', " +
        "tokenize = 'porter unicode61')"

/**
 * Copies each change in `search_documents` into the word index. FTS5 removes a row from an index
 * with external content only when it is given the row's old values. Rows are never updated in
 * place: every other trigger deletes and inserts.
 */
internal val searchDocumentTriggers =
    listOf(
        """
        CREATE TRIGGER search_documents_fts_insert
        AFTER INSERT ON search_documents
        BEGIN
            INSERT INTO entries_fts(rowid, uid, content, created, contentType)
            VALUES (NEW.id, NEW.uid, NEW.content, NEW.created, NEW.contentType);
        END
        """.trimIndent(),
        """
        CREATE TRIGGER search_documents_fts_delete
        AFTER DELETE ON search_documents
        BEGIN
            INSERT INTO entries_fts(entries_fts, rowid, uid, content, created, contentType)
            VALUES ('delete', OLD.id, OLD.uid, OLD.content, OLD.created, OLD.contentType);
        END
        """.trimIndent(),
    )
