package app.logdate.client.database

import androidx.room.Room
import androidx.room.RoomDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString

/**
 * Creates a database builder for the Haystack database stored at [dbFile].
 */
internal fun getDatabaseBuilder(dbFile: Path): RoomDatabase.Builder<LogDateDatabase> =
    Room.databaseBuilder<LogDateDatabase>(
        name = dbFile.absolutePathString(),
    )

internal fun protectDatabaseFile(dbFile: Path) {
    if (!Files.exists(dbFile)) {
        return
    }
    runCatching {
        val permissions = PosixFilePermissions.fromString("rw-------")
        Files.setPosixFilePermissions(dbFile, permissions)
    }.onFailure {
        // Non-POSIX filesystems (e.g. Windows) will throw.
    }
}

/** Closes and seals [journal] when the app exits, so every committed write is encrypted. */
internal fun closeAtExit(journal: DesktopJournal) {
    Runtime.getRuntime().addShutdownHook(Thread { journal.close() })
}

/**
 * True when the journal exists only as a sealed copy, so opening it needs the device key that sealed it. A new
 * key could never open that copy.
 */
fun desktopJournalNeedsExistingKey(): Boolean = DesktopDatabaseVault.isSealed(DATABASE_PATH)

/**
 * The location of the [HaystackDatabase] file.
 *
 * This is platform-specific and is determined by the operating system. Generally, it is located in
 * the user's home directory.
 */
internal val DATABASE_PATH: Path
    get() =
        when {
            System.getProperty("os.name").contains("Windows", ignoreCase = true) -> {
                Path(System.getenv("APPDATA"), "Haystack", DATABASE_NAME)
            }

            System.getProperty("os.name").contains("Mac", ignoreCase = true) -> {
                Path(
                    System.getProperty("user.home"),
                    "Library",
                    "Application Support",
                    "Haystack",
                    DATABASE_NAME,
                )
            }

            else -> {
                Path(
                    System.getProperty("user.home"),
                    ".local",
                    "share",
                    "haystack",
                    DATABASE_NAME,
                )
            }
        }
