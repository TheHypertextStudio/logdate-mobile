package app.logdate.client.database

/**
 * Triggers that keep `search_documents` in step with the tables people write to.
 *
 * Every update trigger names the columns it copies, in `UPDATE OF` and in [anyChanged]. Sync stamps
 * the same rows many times without changing a word, and those writes must not touch the index.
 */
internal val searchIndexContentTriggers =
    listOf(
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER text_notes_fts_insert
        AFTER INSERT ON text_notes
        WHEN NEW.deletedAt IS NULL AND NEW.content_format = 'text'
        BEGIN
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.uid, NEW.content, NEW.created, 'text_note');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER text_notes_fts_content_update
        AFTER UPDATE OF content, content_format, created, deletedAt ON text_notes
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("content", "content_format", "created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid;
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.uid, NEW.content, NEW.created, 'text_note' WHERE NEW.content_format = 'text';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER text_notes_fts_soft_delete
        AFTER UPDATE OF deletedAt ON text_notes
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER text_notes_fts_delete
        AFTER DELETE ON text_notes
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER transcriptions_fts_insert
        AFTER INSERT ON transcriptions
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.noteId AND contentType = 'transcription';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId, NEW.text, audio_notes.created, 'transcription'
            FROM audio_notes
            WHERE audio_notes.uid = NEW.noteId
              AND audio_notes.deletedAt IS NULL
              AND NEW.status = 'COMPLETED'
              AND NEW.text IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER transcriptions_fts_update
        AFTER UPDATE OF noteId, text, status ON transcriptions
        WHEN ${anyChanged("noteId", "text", "status")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.noteId AND contentType = 'transcription';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId, NEW.text, audio_notes.created, 'transcription'
            FROM audio_notes
            WHERE audio_notes.uid = NEW.noteId
              AND audio_notes.deletedAt IS NULL
              AND NEW.status = 'COMPLETED'
              AND NEW.text IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER transcriptions_fts_delete
        AFTER DELETE ON transcriptions
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.noteId AND contentType = 'transcription';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_transcriptions_fts_soft_delete
        AFTER UPDATE OF deletedAt ON audio_notes
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'transcription';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_transcriptions_fts_restore
        AFTER UPDATE OF created, deletedAt ON audio_notes
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.uid AND contentType = 'transcription';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT transcriptions.noteId, transcriptions.text, NEW.created, 'transcription'
            FROM transcriptions
            WHERE transcriptions.noteId = NEW.uid
              AND transcriptions.status = 'COMPLETED'
              AND transcriptions.text IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_transcriptions_fts_delete
        AFTER DELETE ON audio_notes
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'transcription';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER journals_fts_insert
        AFTER INSERT ON journals
        WHEN NEW.deletedAt IS NULL
        BEGIN
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.title || ' ' || COALESCE(NEW.description, ''), NEW.created, 'journal');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER journals_fts_content_update
        AFTER UPDATE OF title, description, created, deletedAt ON journals
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("title", "description", "created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'journal';
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.title || ' ' || COALESCE(NEW.description, ''), NEW.created, 'journal');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER journals_fts_soft_delete
        AFTER UPDATE OF deletedAt ON journals
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'journal';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER journals_fts_delete
        AFTER DELETE ON journals
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'journal';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER media_captions_fts_insert
        AFTER INSERT ON media_captions
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.noteId AND contentType = 'media_caption';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId,
                   NEW.caption,
                   COALESCE(image_notes.created, video_notes.created),
                   'media_caption'
            FROM image_notes
            LEFT JOIN video_notes ON video_notes.uid = NEW.noteId
            WHERE image_notes.uid = NEW.noteId
              AND image_notes.deletedAt IS NULL
            UNION ALL
            SELECT NEW.noteId,
                   NEW.caption,
                   video_notes.created,
                   'media_caption'
            FROM video_notes
            WHERE video_notes.uid = NEW.noteId
              AND video_notes.deletedAt IS NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER media_captions_fts_update
        AFTER UPDATE OF noteId, caption ON media_captions
        WHEN ${anyChanged("noteId", "caption")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.noteId AND contentType = 'media_caption';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId,
                   NEW.caption,
                   COALESCE(image_notes.created, video_notes.created),
                   'media_caption'
            FROM image_notes
            LEFT JOIN video_notes ON video_notes.uid = NEW.noteId
            WHERE image_notes.uid = NEW.noteId
              AND image_notes.deletedAt IS NULL
            UNION ALL
            SELECT NEW.noteId,
                   NEW.caption,
                   video_notes.created,
                   'media_caption'
            FROM video_notes
            WHERE video_notes.uid = NEW.noteId
              AND video_notes.deletedAt IS NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER media_captions_fts_delete
        AFTER DELETE ON media_captions
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.noteId AND contentType = 'media_caption';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER image_notes_media_captions_fts_soft_delete
        AFTER UPDATE OF deletedAt ON image_notes
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'media_caption';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER image_notes_media_captions_fts_restore
        AFTER UPDATE OF created, deletedAt ON image_notes
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.uid AND contentType = 'media_caption';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT media_captions.noteId, media_captions.caption, NEW.created, 'media_caption'
            FROM media_captions
            WHERE media_captions.noteId = NEW.uid;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER image_notes_media_captions_fts_delete
        AFTER DELETE ON image_notes
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'media_caption';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER video_notes_media_captions_fts_soft_delete
        AFTER UPDATE OF deletedAt ON video_notes
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'media_caption';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER video_notes_media_captions_fts_restore
        AFTER UPDATE OF created, deletedAt ON video_notes
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.uid AND contentType = 'media_caption';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT media_captions.noteId, media_captions.caption, NEW.created, 'media_caption'
            FROM media_captions
            WHERE media_captions.noteId = NEW.uid;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER video_notes_media_captions_fts_delete
        AFTER DELETE ON video_notes
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'media_caption';
        END
        """,
        ),
    )

/**
 * A condition that is true when one of [columns] has a new value. `UPDATE OF` alone is not enough:
 * it matches every column an update names, and Room's `@Update` names all of them.
 */
internal fun anyChanged(vararg columns: String): String =
    columns.joinToString(separator = " OR ", prefix = "(", postfix = ")") { column -> "OLD.$column IS NOT NEW.$column" }

internal fun trackedSearchIndexTrigger(definition: String): String {
    val trimmed = definition.trimIndent()
    val endIndex = trimmed.lastIndexOf("\nEND")
    check(endIndex >= 0) { "Invalid trigger definition: missing END" }

    return buildString {
        append(trimmed.substring(0, endIndex))
        append("\n    ")
        append("UPDATE search_index_metadata SET generation = generation + 1 WHERE id = 1;")
        append(trimmed.substring(endIndex))
    }
}
