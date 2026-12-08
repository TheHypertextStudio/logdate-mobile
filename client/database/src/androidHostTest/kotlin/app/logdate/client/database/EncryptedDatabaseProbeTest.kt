package app.logdate.client.database

import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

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

    @Test
    fun `single pass open succeeds with current settings in one attempt`() {
        val attempts = mutableListOf<Boolean>()

        val result =
            openEncryptedDatabaseSinglePass(
                shouldTryLegacy = { true },
                openCurrent = {
                    attempts += false
                    "opened-current"
                },
                openLegacy = {
                    attempts += true
                    "opened-legacy"
                },
            )

        assertEquals("opened-current", result)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `single pass open falls back once to legacy settings on decryption error`() {
        val attempts = mutableListOf<Boolean>()

        val result =
            openEncryptedDatabaseSinglePass(
                shouldTryLegacy = { true },
                openCurrent = {
                    attempts += false
                    throw IllegalStateException("file is not a database")
                },
                openLegacy = {
                    attempts += true
                    "opened-legacy"
                },
            )

        assertEquals("opened-legacy", result)
        assertEquals(listOf(false, true), attempts)
    }

    @Test
    fun `single pass open rethrows newer database version from current without trying legacy`() {
        val newer = NewerDatabaseVersionException(DATABASE_VERSION + 1, DATABASE_VERSION)
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<NewerDatabaseVersionException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { true },
                    openCurrent = {
                        attempts += false
                        throw newer
                    },
                    openLegacy = {
                        attempts += true
                        "must-not-open"
                    },
                )
            }

        assertSame(newer, error)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `single pass open rethrows wrapped newer database version from current without trying legacy`() {
        val newer = NewerDatabaseVersionException(DATABASE_VERSION + 1, DATABASE_VERSION)
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<NewerDatabaseVersionException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { true },
                    openCurrent = {
                        attempts += false
                        throw IllegalStateException("open failed", newer)
                    },
                    openLegacy = {
                        attempts += true
                        "must-not-open"
                    },
                )
            }

        assertSame(newer, error)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `single pass open propagates cancellation from current without trying legacy`() {
        val cancelled = CancellationException("cancelled")
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<CancellationException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { true },
                    openCurrent = {
                        attempts += false
                        throw IllegalStateException("cancelled wrapper", cancelled)
                    },
                    openLegacy = {
                        attempts += true
                        "must-not-open"
                    },
                )
            }

        assertSame(cancelled, error)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `single pass open propagates newer database version from legacy`() {
        val newer = NewerDatabaseVersionException(DATABASE_VERSION + 2, DATABASE_VERSION)
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<NewerDatabaseVersionException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { true },
                    openCurrent = {
                        attempts += false
                        throw IllegalStateException("file is not a database")
                    },
                    openLegacy = {
                        attempts += true
                        throw newer
                    },
                )
            }

        assertSame(newer, error)
        assertEquals(listOf(false, true), attempts)
    }

    @Test
    fun `single pass open skips legacy fallback for fresh database`() {
        val failure = IllegalStateException("open failed on fresh database")
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<IllegalStateException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { false },
                    openCurrent = {
                        attempts += false
                        throw failure
                    },
                    openLegacy = {
                        attempts += true
                        "must-not-open"
                    },
                )
            }

        assertSame(failure, error)
        assertEquals(listOf(false), attempts)
    }

    @Test
    fun `single pass open skips legacy fallback when current fails after validating key`() {
        val storageFailure = IllegalStateException("database or disk is full")
        var keyValidated = false
        val attempts = mutableListOf<Boolean>()

        val error =
            assertFailsWith<IllegalStateException> {
                openEncryptedDatabaseSinglePass(
                    shouldTryLegacy = { !keyValidated },
                    openCurrent = {
                        attempts += false
                        keyValidated = true
                        throw storageFailure
                    },
                    openLegacy = {
                        attempts += true
                        throw IllegalStateException("file is not a database")
                    },
                )
            }

        assertSame(storageFailure, error)
        assertEquals(listOf(false), attempts)
    }
}
