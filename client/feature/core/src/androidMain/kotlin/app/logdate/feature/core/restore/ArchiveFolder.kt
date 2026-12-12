package app.logdate.feature.core.restore

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * An export folder picked through the Storage Access Framework tree picker.
 *
 * A Mac or iPhone export is a plain folder. Restore reads and retains a single ZIP, so the folder is
 * listed by relative path and, when the person imports it, packed into one: every later step (admission,
 * retained recovery, media repair) treats it exactly like a ZIP the person chose.
 */
internal class ArchiveFolder(
    private val resolver: ContentResolver,
    private val tree: Uri,
) {
    data class Entry(
        val path: String,
        val uri: Uri,
    )

    /** The folder's display name, which labels the restore like a file name would. */
    fun displayName(): String? =
        resolver
            .query(rootDocument(), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** Every file under the folder, by path relative to it. Throws when the folder holds more than [limit] entries. */
    fun entries(limit: Int = ENTRY_LIMIT): List<Entry> {
        val files = mutableListOf<Entry>()
        val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to ""))
        var visited = 0
        while (pending.isNotEmpty()) {
            val (documentId, prefix) = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            resolver.query(children, COLUMNS, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    visited++
                    require(visited <= limit) { "Folder has too many files to be an export" }
                    val id = cursor.getString(0)
                    val name = cursor.getString(1)
                    val path = prefix + name
                    if (cursor.getString(2) == Document.MIME_TYPE_DIR) {
                        pending += id to "$path/"
                    } else {
                        files += Entry(path, DocumentsContract.buildDocumentUriUsingTree(tree, id))
                    }
                }
            }
        }
        return files
    }

    fun read(entry: Entry): ByteArray? = resolver.openInputStream(entry.uri)?.use { it.readBytes() }

    /** Packs every file into [target] without compressing again; originals are already compressed. */
    suspend fun packInto(target: File) {
        ZipOutputStream(FileOutputStream(target).buffered()).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION)
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            for (entry in entries()) {
                currentCoroutineContext().ensureActive()
                val input = requireNotNull(resolver.openInputStream(entry.uri)) { "Export file could not be opened" }
                zip.putNextEntry(ZipEntry(entry.path))
                input.use {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = it.read(buffer)
                        if (read == -1) break
                        zip.write(buffer, 0, read)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun rootDocument(): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    companion object {
        /** Matches the native archive's own resource limit, so no real export is refused for size. */
        private const val ENTRY_LIMIT = 100_000
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private val COLUMNS =
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)

        fun isFolder(uri: Uri): Boolean = DocumentsContract.isTreeUri(uri)
    }
}
