package app.logdate.client.database

import androidx.room.useReaderConnection
import app.logdate.client.device.storage.DesktopFileCipher
import kotlinx.coroutines.runBlocking
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicBoolean

/** Another running copy of LogDate already has the journal open. */
class DesktopJournalInUseException : IllegalStateException("Another copy of LogDate has the journal open")

/** The open desktop journal. Closing it seals the database and lets another copy of LogDate open it. */
class DesktopJournal internal constructor(
    val database: LogDateDatabase,
    private val vault: DesktopDatabaseVault,
    private val claim: DesktopJournalClaim,
) : AutoCloseable {
    private val closed = AtomicBoolean()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        claim.use {
            database.close()
            vault.seal()
        }
    }
}

/**
 * Opens the journal at [path] for this copy of LogDate only, and reads from it once so a database that
 * cannot be opened or upgraded fails here instead of on the first screen that needs it.
 *
 * A failure leaves the journal files as they were and gives up the claim, so the caller can try again.
 *
 * @throws DesktopJournalInUseException when another copy has the journal open.
 * @throws EncryptedDatabaseUnavailableException when the sealed copy cannot be decrypted.
 */
fun openDesktopJournal(
    cipher: DesktopFileCipher,
    path: Path = DATABASE_PATH,
): DesktopJournal {
    val claim = DesktopJournalClaim.acquire(path)
    try {
        val vault = DesktopDatabaseVault(cipher, path)
        vault.unseal()
        return DesktopJournal(openVerified(path, vault), vault, claim)
    } catch (failure: Throwable) {
        claim.close()
        throw failure
    }
}

private fun openVerified(
    path: Path,
    vault: DesktopDatabaseVault,
): LogDateDatabase {
    val database = getRoomDatabase(getDatabaseBuilder(path))
    try {
        runBlocking {
            database.useReaderConnection { connection ->
                connection.usePrepared("PRAGMA user_version") { it.step() }
            }
        }
        protectDatabaseFile(path)
        return database
    } catch (failure: Throwable) {
        database.close()
        vault.discardUnsealed()
        throw failure
    }
}

/**
 * An exclusive claim on one journal, held through a lock on a file beside it. The operating system drops the
 * lock when the process ends for any reason, so a crash never leaves the journal claimed.
 */
internal class DesktopJournalClaim private constructor(
    private val channel: FileChannel,
) : AutoCloseable {
    override fun close() = channel.close()

    companion object {
        fun acquire(databasePath: Path): DesktopJournalClaim {
            Files.createDirectories(databasePath.parent)
            val lockPath = databasePath.resolveSibling("${databasePath.fileName}.lock")
            val channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            try {
                channel.tryLock() ?: throw DesktopJournalInUseException()
            } catch (_: OverlappingFileLockException) {
                channel.close()
                throw DesktopJournalInUseException()
            } catch (failure: Throwable) {
                channel.close()
                throw failure
            }
            return DesktopJournalClaim(channel)
        }
    }
}
