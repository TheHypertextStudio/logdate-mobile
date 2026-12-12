package app.logdate.wear.launch

import io.github.aakira.napier.Napier
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Moves a journal that can't be opened out of the way, so a new one can open in its place. Nothing is
 * deleted: the database, its side files and a copy of its key backup go into one folder under
 * [setAsideRoot], where a later version can read them.
 *
 * [setAsideRoot] must be on the same disk as [databaseFile] (both live in the app's data folder), so
 * each move is a rename and can't half-copy a file.
 */
internal class JournalSetAside(
    private val databaseFile: File,
    private val setAsideRoot: File,
    private val keyBackups: List<File>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** True when no journal file is left at [databaseFile], so the next open starts a new journal. */
    fun setAside(): Boolean {
        val journalFiles = JOURNAL_SUFFIXES.map { File(databaseFile.path + it) }.filter(File::exists)
        if (journalFiles.isEmpty()) return true
        val folder = File(setAsideRoot, now().toString())
        return try {
            Files.createDirectories(folder.toPath())
            keyBackups.filter(File::exists).forEach { key ->
                Files.copy(key.toPath(), File(folder, key.name).toPath(), StandardCopyOption.COPY_ATTRIBUTES)
            }
            journalFiles.forEach { file ->
                Files.move(file.toPath(), File(folder, file.name).toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            Napier.w("The watch's journal couldn't be opened; it was set aside in ${folder.name} and a new one opens")
            !databaseFile.exists()
        } catch (e: IOException) {
            Napier.e("The watch's unreadable journal couldn't be set aside", e)
            false
        }
    }

    private companion object {
        val JOURNAL_SUFFIXES = listOf("", "-wal", "-shm", "-journal")
    }
}
