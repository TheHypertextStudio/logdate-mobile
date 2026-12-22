package app.logdate.client.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.SkipQueryVerification
import androidx.room.Transaction
import app.logdate.client.database.INDEX_AMBIENT_SOUNDS_SQL
import app.logdate.client.database.INDEX_JOURNALS_SQL
import app.logdate.client.database.INDEX_MEDIA_CAPTIONS_SQL
import app.logdate.client.database.INDEX_PLACES_SQL
import app.logdate.client.database.INDEX_POSTCARDS_SQL
import app.logdate.client.database.INDEX_REWINDS_SQL
import app.logdate.client.database.INDEX_STICKERS_SQL
import app.logdate.client.database.INDEX_TEXT_NOTES_SQL
import app.logdate.client.database.INDEX_TRANSCRIPTIONS_SQL
import app.logdate.client.database.SEARCH_INDEX_SCHEMA_VERSION
import app.logdate.client.database.SEARCH_SOURCE_ROWS_EXIST_SQL
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Data Access Object for full-text search operations.
 *
 * Uses FTS5 (Full-Text Search) virtual table for fast text search across entries.
 * Supports fuzzy matching, relevance ranking, and boolean operators.
 *
 * Note: @SkipQueryVerification is used because Room cannot validate runtime-managed FTS5
 * virtual tables at compile time. The entries_fts table, the search_documents table it reads and
 * their triggers are created when the database opens; [rebuildIfNeeded] fills them from existing
 * content afterwards. Write to search_documents, never to entries_fts.
 */
@Dao
@SkipQueryVerification
interface SearchDao {
    @Query("SELECT generation FROM search_index_metadata WHERE id = 1")
    suspend fun getGeneration(): Long?

    @Query("SELECT schemaVersion FROM search_index_metadata WHERE id = 1")
    suspend fun getIndexSchemaVersion(): Long?

    @Query("SELECT EXISTS(SELECT 1 FROM entries_fts LIMIT 1)")
    suspend fun hasIndexedEntries(): Boolean

    @Query(SEARCH_SOURCE_ROWS_EXIST_SQL)
    suspend fun hasIndexableContent(): Boolean

    @Query("DELETE FROM search_documents")
    suspend fun clearIndex()

    @Query(INDEX_TEXT_NOTES_SQL)
    suspend fun indexTextNotes()

    @Query(INDEX_TRANSCRIPTIONS_SQL)
    suspend fun indexTranscriptions()

    @Query(INDEX_JOURNALS_SQL)
    suspend fun indexJournals()

    @Query(INDEX_MEDIA_CAPTIONS_SQL)
    suspend fun indexMediaCaptions()

    @Query(INDEX_PLACES_SQL)
    suspend fun indexPlaces()

    @Query(INDEX_REWINDS_SQL)
    suspend fun indexRewinds()

    @Query(INDEX_STICKERS_SQL)
    suspend fun indexStickers()

    @Query(INDEX_POSTCARDS_SQL)
    suspend fun indexPostcards()

    @Query(INDEX_AMBIENT_SOUNDS_SQL)
    suspend fun indexAmbientSounds()

    @Query("INSERT INTO entries_fts(entries_fts) VALUES('optimize')")
    suspend fun optimizeIndex()

    @Query(
        "UPDATE search_index_metadata SET schemaVersion = :schemaVersion, generation = generation + 1, " +
            "lastRebuiltAt = :rebuiltAt WHERE id = 1",
    )
    suspend fun markIndexRebuilt(
        schemaVersion: Long,
        rebuiltAt: Long,
    )

    /**
     * Fills the search index from existing content when it was built by an older version of the
     * index, or is empty while content exists. Writes made since the database opened are already
     * indexed by triggers, so rebuilding replaces them with identical rows.
     *
     * @return true when the index was rebuilt
     */
    @Transaction
    suspend fun rebuildIfNeeded(): Boolean {
        val current = getIndexSchemaVersion() == SEARCH_INDEX_SCHEMA_VERSION
        if (current && (hasIndexedEntries() || !hasIndexableContent())) return false
        clearIndex()
        indexTextNotes()
        indexTranscriptions()
        indexJournals()
        indexMediaCaptions()
        indexPlaces()
        indexRewinds()
        indexStickers()
        indexPostcards()
        indexAmbientSounds()
        optimizeIndex()
        markIndexRebuilt(SEARCH_INDEX_SCHEMA_VERSION, Clock.System.now().toEpochMilliseconds())
        return true
    }

    /**
     * Emits whenever the runtime-managed search index changes or is rebuilt.
     */
    @Query("SELECT generation FROM search_index_metadata WHERE id = 1")
    fun observeGeneration(): Flow<Long?>

    @Query(
        """
        SELECT uid, content, created, contentType
        FROM entries_fts
        ORDER BY created DESC
        """,
    )
    suspend fun getIndexedEntries(): List<SearchResultEntity>

    /**
     * Searches all entries using FTS5 MATCH operator.
     *
     * Returns results ordered by relevance (rank) and then by date (newest first).
     * The query supports:
     * - Simple text search: "hello world"
     * - Boolean operators: "hello AND world", "hello OR world", "hello NOT world"
     * - Phrase search: "\"hello world\""
     * - Prefix search: "hel*"
     *
     * @param query The search query (will be used in FTS5 MATCH clause)
     * @param limit Maximum number of results to return
     * @return List of search results ordered by relevance and date
     */
    @Query(
        """
        SELECT uid, content, created, contentType
        FROM entries_fts
        WHERE entries_fts MATCH :query
        ORDER BY bm25(entries_fts), created DESC
        LIMIT :limit
    """,
    )
    suspend fun search(
        query: String,
        limit: Int,
    ): List<SearchResultEntity>

    /**
     * Searches entries with a limit on the number of results.
     *
     * Useful for showing a limited number of search suggestions.
     *
     * @param query The search query
     * @param limit Maximum number of results to return
     * @return List of limited search results
     */
    @Query(
        """
        SELECT
            uid,
            snippet(entries_fts, 1, '[', ']', '...', 16) as content,
            created,
            contentType
        FROM entries_fts
        WHERE entries_fts MATCH :query
        ORDER BY bm25(entries_fts), created DESC
        LIMIT :limit
    """,
    )
    suspend fun searchWithLimit(
        query: String,
        limit: Int,
    ): List<SearchResultEntity>

    /**
     * Searches entries with highlighted snippets.
     *
     * Uses FTS5's snippet() function to return excerpts with search term highlighting.
     * Markers: '[' and ']' surround matching terms in the snippet.
     *
     * @param query The search query
     * @param limit Maximum number of results to return
     * @return List of search results with highlighted snippets
     */
    @Query(
        """
        SELECT
            uid,
            snippet(entries_fts, 1, '[', ']', '...', 20) as content,
            created,
            contentType
        FROM entries_fts
        WHERE entries_fts MATCH :query
        ORDER BY bm25(entries_fts), created DESC
        LIMIT :limit
    """,
    )
    suspend fun searchWithSnippets(
        query: String,
        limit: Int,
    ): List<SearchResultEntity>

    /**
     * Searches all indexed content with FTS5 relevance ranking.
     *
     * Returns results with snippet highlighting and rank scores. This is the
     * primary query path for universal search — a single query covers all
     * content types (text notes, transcriptions, journals, places, etc.).
     *
     * @param query The search query (FTS5 syntax)
     * @param limit Maximum number of results
     * @return Ranked results with snippet content
     */
    @Query(
        """
        SELECT
            uid,
            snippet(entries_fts, 1, '[', ']', '...', 24) as content,
            created,
            contentType,
            bm25(entries_fts) as result_rank
        FROM entries_fts
        WHERE entries_fts MATCH :query
        ORDER BY bm25(entries_fts), created DESC
        LIMIT :limit
    """,
    )
    suspend fun searchRanked(
        query: String,
        limit: Int = 50,
    ): List<RankedSearchResultEntity>

    /**
     * Short-query ranked search with a smaller snippet window and capped result count.
     */
    @Query(
        """
        SELECT
            uid,
            snippet(entries_fts, 1, '[', ']', '...', 16) as content,
            created,
            contentType,
            bm25(entries_fts) as result_rank
        FROM entries_fts
        WHERE entries_fts MATCH :query
        ORDER BY bm25(entries_fts), created DESC
        LIMIT :limit
        """,
    )
    suspend fun searchRankedShortQuery(
        query: String,
        limit: Int,
    ): List<RankedSearchResultEntity>

    /**
     * Searches entries that belong to a specific journal.
     *
     * Joins the FTS index with the journal_content_links table to scope results.
     *
     * @param query The search query (FTS5 syntax)
     * @param journalId The journal to search within
     * @param limit Maximum number of results
     * @return Ranked results scoped to the journal
     */
    @Query(
        """
        SELECT
            f.uid,
            snippet(entries_fts, 1, '[', ']', '...', 24) as content,
            f.created,
            f.contentType,
            bm25(entries_fts) as result_rank
        FROM entries_fts f
        INNER JOIN journal_content_links jcl ON f.uid = jcl.content_id
        WHERE entries_fts MATCH :query
          AND jcl.journal_id = :journalId
        ORDER BY bm25(entries_fts), f.created DESC
        LIMIT :limit
        """,
    )
    suspend fun searchInJournal(
        query: String,
        journalId: String,
        limit: Int = 50,
    ): List<RankedSearchResultEntity>

    /**
     * Ranked search narrowed by content type, creation window, person and place.
     *
     * Every narrowing option is applied inside the query, before [limit], so a narrowed search
     * returns the best matches within the narrowing rather than the narrowed remainder of the
     * best matches overall. Pass `null` for an option that should not narrow the results.
     *
     * @param typesEnabled Whether [types] narrows the results. When false, [types] is ignored.
     * @param types FTS content type values to keep when [typesEnabled] is true.
     * @param personId Keep results linked to this person through an active link.
     * @param placeId Keep results captured at this place, and the place itself.
     * @param createdFrom Keep results created at or after this epoch-millisecond instant.
     * @param createdBefore Keep results created before this epoch-millisecond instant.
     */
    @Query(
        "SELECT f.uid AS uid, " +
            "snippet(entries_fts, 1, '[', ']', '...', 24) AS content, " +
            "f.created AS created, " +
            "f.contentType AS contentType, " +
            "bm25(entries_fts) AS result_rank " +
            "FROM entries_fts f " +
            "WHERE entries_fts MATCH :query " +
            SCOPE_FILTERS +
            "ORDER BY bm25(entries_fts), f.created DESC " +
            "LIMIT :limit",
    )
    suspend fun searchScoped(
        query: String,
        typesEnabled: Boolean,
        types: List<String>,
        personId: String?,
        placeId: String?,
        createdFrom: Long?,
        createdBefore: Long?,
        limit: Int,
    ): List<RankedSearchResultEntity>

    /**
     * Counts matches by content type under the same narrowing as [searchScoped]. There is no limit,
     * so counts cover every match in the index. Pass a disabled or null option for the dimension
     * being counted so a count describes what choosing that option would leave.
     */
    @Query(
        "SELECT f.contentType AS contentType, COUNT(*) AS total " +
            "FROM entries_fts f " +
            "WHERE entries_fts MATCH :query " +
            SCOPE_FILTERS +
            "GROUP BY f.contentType",
    )
    suspend fun countByContentType(
        query: String,
        typesEnabled: Boolean,
        types: List<String>,
        personId: String?,
        placeId: String?,
        createdFrom: Long?,
        createdBefore: Long?,
    ): List<ContentTypeCount>

    /**
     * Counts matches by the place they were captured at, skipping the places themselves and
     * results with no place. See [countByContentType] for how to use the narrowing options.
     */
    @Query(
        "SELECT " + PLACE_OF_ROW + " AS placeId, COUNT(*) AS total " +
            "FROM entries_fts f " +
            "WHERE entries_fts MATCH :query AND f.contentType <> 'place' " +
            SCOPE_FILTERS +
            "GROUP BY placeId HAVING placeId IS NOT NULL",
    )
    suspend fun countByPlace(
        query: String,
        typesEnabled: Boolean,
        types: List<String>,
        personId: String?,
        placeId: String?,
        createdFrom: Long?,
        createdBefore: Long?,
    ): List<PlaceCount>

    /**
     * Counts matches by the people actively linked to them. A match linked to several people is
     * counted once for each. See [countByContentType] for how to use the narrowing options.
     */
    @Query(
        "SELECT link.person_id AS personId, COUNT(DISTINCT f.uid) AS total " +
            "FROM entries_fts f " +
            "INNER JOIN person_links link ON link.target_id = f.uid " +
            "AND link.target_type = 'ENTRY' AND link.status = 'ACTIVE' " +
            "WHERE entries_fts MATCH :query " +
            SCOPE_FILTERS +
            "GROUP BY link.person_id",
    )
    suspend fun countByPerson(
        query: String,
        typesEnabled: Boolean,
        types: List<String>,
        personId: String?,
        placeId: String?,
        createdFrom: Long?,
        createdBefore: Long?,
    ): List<PersonCount>

    /**
     * Lists the creation time of every match, oldest first, so callers can bucket matches by
     * period in their own time zone. See [countByContentType] for the narrowing options.
     */
    @Query(
        "SELECT f.created AS created " +
            "FROM entries_fts f " +
            "WHERE entries_fts MATCH :query " +
            SCOPE_FILTERS +
            "ORDER BY f.created",
    )
    suspend fun findCreatedTimes(
        query: String,
        typesEnabled: Boolean,
        types: List<String>,
        personId: String?,
        placeId: String?,
        createdFrom: Long?,
        createdBefore: Long?,
    ): List<Long>

    /**
     * Returns indexed terms for typo-tolerant fallback against the FTS vocabulary.
     *
     * The range finds the terms without reading the whole vocabulary, which `LIKE` alone would do.
     * 1114111 is the highest code point, so it sorts after anything that can follow [prefix].
     *
     * @param prefix Lowercase, as the index stores its terms.
     */
    @Query(
        """
        SELECT term
        FROM entries_fts_vocab
        WHERE term BETWEEN :prefix AND :prefix || char(1114111)
          AND term LIKE :prefix || '%'
          AND length(term) BETWEEN :minLength AND :maxLength
        ORDER BY doc DESC, cnt DESC
        LIMIT :limit
        """,
    )
    suspend fun findVocabularyTerms(
        prefix: String,
        minLength: Int,
        maxLength: Int,
        limit: Int,
    ): List<String>
}

/**
 * The place a search row was captured at, as a SQL expression over an `entries_fts` alias `f`.
 *
 * A place row is its own place. Notes, recordings and media carry a place id; rows with no place
 * (journals, rewinds, stickers, postcards) evaluate to null and so never match a place.
 */
private const val PLACE_OF_ROW =
    "CASE f.contentType " +
        "WHEN 'text_note' THEN (SELECT t.place_id FROM text_notes t WHERE t.uid = f.uid) " +
        "WHEN 'transcription' THEN (SELECT a.place_id FROM audio_notes a WHERE a.uid = f.uid) " +
        "WHEN 'ambient_sound' THEN (SELECT a.place_id FROM audio_notes a WHERE a.uid = f.uid) " +
        "WHEN 'media_caption' THEN COALESCE(" +
        "(SELECT i.place_id FROM image_notes i WHERE i.uid = f.uid), " +
        "(SELECT v.place_id FROM video_notes v WHERE v.uid = f.uid)) " +
        "WHEN 'place' THEN f.uid " +
        "END"

/**
 * Narrowing clauses shared by scoped searches and counts. Expects the `entries_fts` alias `f` and
 * the parameters `typesEnabled`, `types`, `personId`, `placeId`, `createdFrom` and `createdBefore`.
 */
private const val SCOPE_FILTERS =
    "AND (:typesEnabled = 0 OR f.contentType IN (:types)) " +
        "AND (:createdFrom IS NULL OR f.created >= :createdFrom) " +
        "AND (:createdBefore IS NULL OR f.created < :createdBefore) " +
        "AND (:placeId IS NULL OR " + PLACE_OF_ROW + " = :placeId) " +
        "AND (:personId IS NULL OR EXISTS (" +
        "SELECT 1 FROM person_links pf " +
        "WHERE pf.person_id = :personId AND pf.target_id = f.uid " +
        "AND pf.target_type = 'ENTRY' AND pf.status = 'ACTIVE')) "

/** The number of search matches of one FTS content type. */
data class ContentTypeCount(
    val contentType: String,
    val total: Int,
)

/** The number of search matches captured at one place. */
data class PlaceCount(
    val placeId: String,
    val total: Int,
)

/** The number of search matches actively linked to one person. */
data class PersonCount(
    val personId: String,
    val total: Int,
)

/**
 * Entity representing a ranked search result with FTS5 relevance score.
 */
data class RankedSearchResultEntity(
    val uid: String,
    val content: String,
    val created: Long,
    val contentType: String,
    @ColumnInfo(name = "result_rank")
    val rank: Double,
) {
    /** Parses the string [uid] into a [Uuid]. */
    fun getUuid(): Uuid = Uuid.parse(uid)

    /** Converts the epoch-millisecond [created] timestamp to an [Instant]. */
    fun getCreatedInstant(): Instant = Instant.fromEpochMilliseconds(created)
}

/**
 * Entity representing a search result from the FTS table.
 *
 * This is a simplified entity that contains just the essential search result information.
 * The actual full entity can be loaded from the source tables using the uid.
 */
data class SearchResultEntity(
    val uid: String,
    val content: String,
    val created: Long,
    val contentType: String,
) {
    /**
     * Converts the string UID to a Uuid.
     */
    fun getUuid(): Uuid = Uuid.parse(uid)

    /**
     * Converts the timestamp to an Instant.
     */
    fun getCreatedInstant(): Instant = Instant.fromEpochMilliseconds(created)

    /**
     * Returns true if this is a text note result.
     */
    fun isTextNote(): Boolean = contentType == "text_note"

    /**
     * Returns true if this is a transcription result.
     */
    fun isTranscription(): Boolean = contentType == "transcription"
}
