package app.logdate.wear.launch

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StorageReserveTest {
    private val dir: File = Files.createTempDirectory("reserve").toFile()
    private val file = File(dir, "storage-reserve")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun refillWritesTheWholeReserveWithRealBytes() {
        StorageReserve(file, sizeBytes = 200_000, spareBytes = 0, usableSpace = { Long.MAX_VALUE }).refill()
        assertEquals(200_000, file.length())
        assertFalse(File(file.path + ".part").exists())
    }

    @Test
    fun refillLeavesTheSpaceAloneWhenTheWatchIsNearlyFull() {
        StorageReserve(file, sizeBytes = 200_000, spareBytes = 1_000_000, usableSpace = { 1_100_000 }).refill()
        assertFalse(file.exists())
    }

    @Test
    fun releaseFreesTheReserveOnceAndThenHasNothingLeft() {
        val reserve = StorageReserve(file, sizeBytes = 200_000, spareBytes = 0, usableSpace = { Long.MAX_VALUE })
        reserve.refill()
        assertTrue(reserve.release())
        assertFalse(file.exists())
        assertFalse(reserve.release())
    }

    @Test
    fun releaseClearsAHalfWrittenReserve() {
        File(file.path + ".part").writeBytes(ByteArray(10))
        assertFalse(StorageReserve(file, usableSpace = { 0 }).release())
        assertFalse(File(file.path + ".part").exists())
    }

    @Test
    fun refillReplacesAReserveOfTheWrongSize() {
        file.writeBytes(ByteArray(10))
        StorageReserve(file, sizeBytes = 200_000, spareBytes = 0, usableSpace = { Long.MAX_VALUE }).refill()
        assertEquals(200_000, file.length())
    }
}
