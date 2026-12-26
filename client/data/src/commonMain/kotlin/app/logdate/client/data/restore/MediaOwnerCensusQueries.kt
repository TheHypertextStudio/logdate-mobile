package app.logdate.client.data.restore

/** All tables that can retain a local media reference, including soft-deleted rows. */
fun collectAndroidMediaOwnerReferences(query: (String) -> List<String?>): Set<String> =
    buildSet {
        listOf(
            "SELECT contentUri FROM image_notes",
            "SELECT contentUri FROM video_notes",
            "SELECT contentUri FROM audio_notes",
            "SELECT coverImageUri FROM journals",
            "SELECT cover_image_uri FROM events",
            "SELECT uri FROM rewind_image_content",
            "SELECT uri FROM rewind_video_content",
            "SELECT photo_uri FROM people",
            "SELECT artwork_uri FROM stickers",
            "SELECT mask_uri FROM stickers",
            "SELECT source_media_ref FROM stickers",
            "SELECT mediaUri FROM transcriptions",
            "SELECT contentUri FROM storage_metadata",
            "SELECT uri FROM indexed_media_images",
            "SELECT uri FROM indexed_media_videos",
            "SELECT uri FROM media_images",
        ).forEach { sql -> query(sql).filterNotNull().forEach(::add) }
    }

/**
 * Which of [fileNames] any row in the database mentions, in any text column of any table.
 *
 * Postcards and carousels keep their photos inside a JSON document, and new tables appear over
 * time, so this looks everywhere instead of at a list of columns. [query] runs a statement with its
 * arguments and returns its rows.
 */
fun findMediaNamesInDatabase(
    fileNames: Set<String>,
    query: (sql: String, arguments: List<String>) -> List<List<String?>>,
): Set<String> {
    if (fileNames.isEmpty()) return emptySet()
    val names = fileNames.toList()
    val tables =
        query("SELECT name FROM sqlite_master WHERE type = 'table'", emptyList())
            .mapNotNull { it.first() }
            .filterNot { it in TABLES_WITHOUT_MEDIA_OWNERS || it.startsWith("sqlite_") || "_fts" in it }
    return buildSet {
        tables.forEach { table ->
            val columns =
                query("SELECT name FROM pragma_table_info(?1) WHERE upper(type) = 'TEXT'", listOf(table)).mapNotNull { it.first() }
            if (columns.isEmpty()) return@forEach
            // One pass over the table, answering for every name at once. Text shorter than a reference is skipped.
            val found =
                names.indices.joinToString { index ->
                    "MAX(${columns.joinToString(" OR ") { "COALESCE(instr(\"$it\", ?${index + 1}), 0) > 0" }})"
                }
            val longEnough = columns.joinToString(" OR ") { "length(\"$it\") >= $SHORTEST_REFERENCE" }
            val row = query("SELECT $found FROM \"$table\" WHERE $longEnough", names).firstOrNull() ?: return@forEach
            names.forEachIndexed { index, name -> if (row[index] == "1") add(name) }
        }
    }
}

/**
 * Tables that mention a file without using it. Sync keeps a record of every upload, including those
 * of deleted entries.
 */
private val TABLES_WITHOUT_MEDIA_OWNERS = setOf("sync_records", "android_metadata", "room_master_table")

/** Shorter than any stored reference to LogDate's own media, and longer than an ID. */
private const val SHORTEST_REFERENCE = 37
