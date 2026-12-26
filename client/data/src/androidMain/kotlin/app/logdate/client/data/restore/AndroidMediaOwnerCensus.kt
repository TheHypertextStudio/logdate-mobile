package app.logdate.client.data.restore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.logdate.client.data.notes.drafts.LocalEntryDraftStore
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.media.storage.MediaOwnerCensus
import kotlinx.coroutines.flow.first

/** Reads Room and local draft owners together; failures intentionally abort collection. */
class AndroidMediaOwnerCensus(
    private val database: LogDateDatabase,
    private val mainPreferences: DataStore<Preferences>,
    private val entryDrafts: LocalEntryDraftStore,
) : MediaOwnerCensus {
    override suspend fun references(): Set<String> =
        buildSet {
            addAll(
                collectAndroidMediaOwnerReferences { sql ->
                    database.openHelper.readableDatabase.query(sql).use { cursor ->
                        buildList { while (cursor.moveToNext()) if (!cursor.isNull(0)) add(cursor.getString(0)) }
                    }
                },
            )
            addAll(
                nativeTransferDraftMediaReferences(
                    mainPreferences.data.first(),
                    entryDrafts.getAllDrafts(),
                ),
            )
        }

    /** Looks in the whole database and in every saved setting, where a profile photo and unsettled sync conflicts live. */
    override suspend fun mentioned(fileNames: Set<String>): Set<String> {
        val inDatabase =
            findMediaNamesInDatabase(fileNames) { sql, arguments ->
                database.openHelper.readableDatabase.query(sql, arguments.toTypedArray()).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(List(cursor.columnCount) { if (cursor.isNull(it)) null else cursor.getString(it) })
                    }
                }
            }
        val settings =
            mainPreferences.data
                .first()
                .asMap()
                .values
                .flatMap { value -> if (value is Set<*>) value.map(Any?::toString) else listOf(value.toString()) }
        return inDatabase + fileNames.filter { name -> settings.any { name in it } }
    }
}
