package app.logdate.client.database

import app.logdate.client.device.storage.DesktopFileCipher
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopJournalTest {
    private val directory = Files.createTempDirectory("desktop-journal")
    private val database = directory.resolve("logdate")
    private val sealed = directory.resolve("logdate.enc")

    private object CopyingCipher : DesktopFileCipher {
        override fun encryptFile(
            source: Path,
            target: Path,
        ) {
            Files.copy(source, target)
        }

        override fun decryptFile(
            source: Path,
            target: Path,
        ) {
            Files.copy(source, target)
        }
    }

    @Test
    fun `a second copy is refused until the first one closes the journal`() {
        val first = openDesktopJournal(CopyingCipher, database)

        assertFailsWith<DesktopJournalInUseException> { openDesktopJournal(CopyingCipher, database) }

        first.close()
        openDesktopJournal(CopyingCipher, database).close()
    }

    @Test
    fun `closing seals the journal and closing twice changes nothing more`() {
        val journal = openDesktopJournal(CopyingCipher, database)

        journal.close()
        val sealedBytes = Files.readAllBytes(sealed)
        journal.close()

        assertFalse(Files.exists(database), "the unencrypted journal was left behind")
        assertContentEquals(sealedBytes, Files.readAllBytes(sealed))
    }

    @Test
    fun `a sealed journal that is not a database is left unchanged and can be tried again`() {
        val original = ByteArray(8192) { (it % 251).toByte() }
        Files.write(sealed, original)

        repeat(2) {
            val failure = assertFails { openDesktopJournal(CopyingCipher, database) }
            assertFalse(failure is DesktopJournalInUseException, "a failed attempt kept its claim on the journal")
        }

        assertContentEquals(original, Files.readAllBytes(sealed))
        assertFalse(Files.exists(database), "the unreadable decrypted copy was left behind")
    }

    @Test
    fun `an unencrypted journal that cannot be opened is kept`() {
        val original = ByteArray(8192) { (it % 251).toByte() }
        Files.write(database, original)

        assertFails { openDesktopJournal(CopyingCipher, database) }

        assertTrue(Files.exists(database))
        assertContentEquals(original, Files.readAllBytes(database))
    }
}
