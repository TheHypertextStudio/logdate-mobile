package app.logdate.client.database

/**
 * Triggers for places, rewinds and other context around entries. Saving a place or a rewind again
 * replaces its row without running the delete trigger, so those insert triggers delete first.
 */
internal val searchIndexContextTriggers =
    listOf(
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER places_fts_insert
        AFTER INSERT ON places
        WHEN NEW.deleted_at IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.id AND contentType = 'place';
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.name || ' ' || COALESCE(NEW.description, ''), NEW.created, 'place');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER places_fts_content_update
        AFTER UPDATE OF name, description, created, deleted_at ON places
        WHEN NEW.deleted_at IS NULL AND ${anyChanged("name", "description", "created", "deleted_at")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'place';
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.name || ' ' || COALESCE(NEW.description, ''), NEW.created, 'place');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER places_fts_soft_delete
        AFTER UPDATE OF deleted_at ON places
        WHEN NEW.deleted_at IS NOT NULL AND OLD.deleted_at IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'place';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER places_fts_delete
        AFTER DELETE ON places
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'place';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER rewinds_fts_insert
        AFTER INSERT ON rewinds
        WHEN NEW.title IS NOT NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.uid AND contentType = 'rewind';
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.uid, NEW.title, NEW.generationDate, 'rewind');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER rewinds_fts_update
        AFTER UPDATE OF title, generationDate ON rewinds
        WHEN ${anyChanged("title", "generationDate")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'rewind';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.uid, NEW.title, NEW.generationDate, 'rewind'
            WHERE NEW.title IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER rewinds_fts_delete
        AFTER DELETE ON rewinds
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'rewind';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER stickers_fts_insert
        AFTER INSERT ON stickers
        WHEN NEW.label IS NOT NULL
        BEGIN
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.label, NEW.created_at, 'sticker');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER stickers_fts_update
        AFTER UPDATE OF label, created_at ON stickers
        WHEN ${anyChanged("label", "created_at")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'sticker';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.id, NEW.label, NEW.created_at, 'sticker'
            WHERE NEW.label IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER stickers_fts_delete
        AFTER DELETE ON stickers
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'sticker';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER postcards_fts_insert
        AFTER INSERT ON postcards
        WHEN NEW.title IS NOT NULL
        BEGIN
            INSERT INTO search_documents(uid, content, created, contentType)
            VALUES (NEW.id, NEW.title, NEW.created_at, 'postcard');
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER postcards_fts_update
        AFTER UPDATE OF title, created_at ON postcards
        WHEN ${anyChanged("title", "created_at")}
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'postcard';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.id, NEW.title, NEW.created_at, 'postcard'
            WHERE NEW.title IS NOT NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER postcards_fts_delete
        AFTER DELETE ON postcards
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.id AND contentType = 'postcard';
        END
        """,
        ),
        // Each audio_tag row becomes a searchable ambient_sound entry on
        // its parent note's uid. Multiple tags per note share the same
        // (uid, contentType), which is allowed to repeat, so the
        // sound text accumulates across rows and a single search query
        // ranks the note by how many of its detected sounds match.
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_tags_fts_insert
        AFTER INSERT ON audio_tags
        BEGIN
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId, NEW.soundName, audio_notes.created, 'ambient_sound'
            FROM audio_notes
            WHERE audio_notes.uid = NEW.noteId
              AND audio_notes.deletedAt IS NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_tags_fts_update
        AFTER UPDATE OF noteId, soundName ON audio_tags
        WHEN ${anyChanged("noteId", "soundName")}
        BEGIN
            DELETE FROM search_documents
            WHERE uid = OLD.noteId
              AND contentType = 'ambient_sound'
              AND content = OLD.soundName;
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT NEW.noteId, NEW.soundName, audio_notes.created, 'ambient_sound'
            FROM audio_notes
            WHERE audio_notes.uid = NEW.noteId
              AND audio_notes.deletedAt IS NULL;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_tags_fts_delete
        AFTER DELETE ON audio_tags
        BEGIN
            DELETE FROM search_documents
            WHERE uid = OLD.noteId
              AND contentType = 'ambient_sound'
              AND content = OLD.soundName;
        END
        """,
        ),
        // Cascade FTS cleanup with the parent audio note. The Room
        // foreign-key cascade fires the audio_tags_fts_delete trigger
        // for each tag row, but soft-delete (deletedAt) leaves the rows
        // in place — that path is handled here.
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_audio_tags_fts_soft_delete
        AFTER UPDATE OF deletedAt ON audio_notes
        WHEN NEW.deletedAt IS NOT NULL AND OLD.deletedAt IS NULL
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'ambient_sound';
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_audio_tags_fts_restore
        AFTER UPDATE OF created, deletedAt ON audio_notes
        WHEN NEW.deletedAt IS NULL AND ${anyChanged("created", "deletedAt")}
        BEGIN
            DELETE FROM search_documents WHERE uid = NEW.uid AND contentType = 'ambient_sound';
            INSERT INTO search_documents(uid, content, created, contentType)
            SELECT audio_tags.noteId, audio_tags.soundName, NEW.created, 'ambient_sound'
            FROM audio_tags
            WHERE audio_tags.noteId = NEW.uid;
        END
        """,
        ),
        trackedSearchIndexTrigger(
            """
        CREATE TRIGGER audio_notes_audio_tags_fts_delete
        AFTER DELETE ON audio_notes
        BEGIN
            DELETE FROM search_documents WHERE uid = OLD.uid AND contentType = 'ambient_sound';
        END
        """,
        ),
    )
