package app.logdate.feature.core.export

import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream

/**
 * Writes a file and flushes it to storage after every [syncEveryBytes], so writing a large archive
 * never leaves more than that much unwritten data in memory. Without it, a phone with little memory
 * and slow storage can run out of memory while a gibibyte archive is copied, and the system closes
 * the app before the restore finishes.
 */
class WritebackFileOutputStream(
    file: File,
    private val syncEveryBytes: Long = DEFAULT_SYNC_EVERY_BYTES,
) : FilterOutputStream(FileOutputStream(file)) {
    private val file = out as FileOutputStream
    private var unsynced = 0L

    init {
        require(syncEveryBytes > 0)
    }

    override fun write(b: Int) {
        file.write(b)
        wrote(1)
    }

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        file.write(b, off, len)
        wrote(len)
    }

    private fun wrote(count: Int) {
        unsynced += count
        if (unsynced >= syncEveryBytes) {
            file.fd.sync()
            unsynced = 0
        }
    }

    companion object {
        const val DEFAULT_SYNC_EVERY_BYTES: Long = 16L shl 20
    }
}
