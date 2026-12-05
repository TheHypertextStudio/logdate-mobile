package app.logdate.client.database

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EncryptedDatabaseProbeTest {
    @Test
    fun `a journal that opens with current settings is keyed once`() {
        val attempts = mutableListOf<Boolean>()

        val probe =
            probeEncryptedDatabase { legacy ->
                attempts += legacy
                31
            }

        assertEquals(EncryptedDatabaseProbe(version = 31, needsLegacySettings = false), probe)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `a journal from older SQLCipher settings falls back to the legacy settings`() {
        val attempts = mutableListOf<Boolean>()

        val probe =
            probeEncryptedDatabase { legacy ->
                attempts += legacy
                if (!legacy) throw IllegalStateException("file is not a database")
                12
            }

        assertEquals(EncryptedDatabaseProbe(version = 12, needsLegacySettings = true), probe)
        assertEquals(listOf(false, true), attempts)
    }

    @Test
    fun `a journal this key cannot open reports no probe`() {
        assertNull(probeEncryptedDatabase { throw IllegalStateException("file is not a database") })
    }
}
