package app.logdate.wear.launch

import io.github.aakira.napier.Napier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * A few megabytes the watch app holds back so a full watch can still open its journal.
 *
 * SQLite can't open a journal, or even read one, on a full disk: it needs room for its shared-memory
 * and write-ahead files first. When the journal fails to open for lack of space, [release] deletes the
 * reserve and startup tries again, which gives SQLite that room. [refill] puts the reserve back once
 * the watch has plenty of space again, so it never takes the last free space.
 *
 * The file is written with real bytes, not extended with setLength, because a sparse file holds no
 * disk blocks and would free nothing.
 */
internal class StorageReserve(
    private val file: File,
    private val sizeBytes: Long = DEFAULT_SIZE_BYTES,
    private val spareBytes: Long = DEFAULT_SPARE_BYTES,
    private val usableSpace: () -> Long = { file.parentFile?.usableSpace ?: 0L },
) {
    /** Deletes the reserve. True when it held space that is now free. */
    fun release(): Boolean {
        partFile().delete()
        if (!file.exists()) return false
        val held = file.length()
        val deleted = file.delete()
        if (deleted) Napier.w("Released the watch's storage reserve ($held bytes) so its journal can open")
        return deleted && held > 0
    }

    /** Writes the reserve again when it is missing and the watch has [spareBytes] free beyond it. */
    fun refill() {
        if (file.length() == sizeBytes) return
        if (usableSpace() < sizeBytes + spareBytes) return
        val part = partFile()
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(part).use { out ->
                val chunk = ByteArray(CHUNK_BYTES)
                var written = 0L
                while (written < sizeBytes) {
                    val count = minOf(CHUNK_BYTES.toLong(), sizeBytes - written).toInt()
                    out.write(chunk, 0, count)
                    written += count
                }
                out.fd.sync()
            }
            if (!part.renameTo(file)) throw IOException("Couldn't move the storage reserve into place")
        } catch (error: IOException) {
            part.delete()
            Napier.w("Couldn't write the watch's storage reserve; trying again at the next start", error)
        }
    }

    private fun partFile(): File = File(file.path + ".part")

    companion object {
        const val DEFAULT_SIZE_BYTES: Long = 4L * 1024 * 1024
        const val DEFAULT_SPARE_BYTES: Long = 64L * 1024 * 1024
        private const val CHUNK_BYTES = 64 * 1024
    }
}
