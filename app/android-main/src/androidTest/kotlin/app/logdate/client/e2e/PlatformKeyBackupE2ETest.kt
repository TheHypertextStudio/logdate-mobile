package app.logdate.client.e2e

import android.accounts.AccountManager
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.logdate.client.device.crypto.AccountIdentityBackup
import app.logdate.client.device.crypto.BlockStoreBytes
import app.logdate.client.device.crypto.BlockStoreIdentityKeyBackupStore
import app.logdate.client.device.crypto.IdentityKeyBackupStore
import app.logdate.client.device.crypto.LayeredIdentityKeyBackupStore
import app.logdate.client.device.crypto.PlayServicesBlockStoreBytes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/**
 * The journal key's Block Store copy against Google Play services on a Gradle Managed Device.
 *
 * It proves what one device can: the root record goes into Block Store and comes back intact, a
 * missing app-private copy is restored from it, the cloud is asked for only when Block Store can
 * encrypt end to end and the person has not chosen "Keep my key on this device only", and signing
 * out clears it. Restoring onto another phone, or after an uninstall, needs a device signed into a
 * Google account with Backup turned on, which a managed emulator is not; the evidence file records
 * whether this device had one, so the result is never mistaken for that check.
 */
@RunWith(AndroidJUnit4::class)
class PlatformKeyBackupE2ETest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val bytes = RecordingBlockStoreBytes(PlayServicesBlockStoreBytes(context))

    /** These tests replace and clear LogDate's Block Store entry, so they run only on an emulator. */
    private val onEmulator = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"

    @Before fun requireManagedDevice() =
        check(onEmulator) {
            "Run on a Gradle Managed Device; this test clears the key backup"
        }

    @After fun clearMirror() =
        runBlocking {
            if (onEmulator) BlockStoreIdentityKeyBackupStore(bytes).clear()
        }

    @Test fun rootRecordRoundTripsThroughPlayServicesAndRestoresAMissingPrimary() =
        runBlocking {
            val mirror = BlockStoreIdentityKeyBackupStore(bytes)
            mirror.clear()
            assertFalse(mirror.hasRootBackup())

            val identity = AccountIdentityBackup("did:plc:${randomHex(12)}", Random.nextBytes(32), Random.nextBytes(32))
            val primary = MemoryIdentityKeyBackupStore()
            LayeredIdentityKeyBackupStore(primary, mirror).writeAccountIdentity(identity)
            val stored = checkNotNull(mirror.readAccountIdentity()) { "Block Store returned no root record" }
            assertSame(identity, stored)

            // The app-private file is gone, as after a reinstall that Auto Backup did not cover.
            val emptyPrimary = MemoryIdentityKeyBackupStore()
            val layered = LayeredIdentityKeyBackupStore(emptyPrimary, mirror)
            val restored = checkNotNull(layered.readAccountIdentity()) { "The mirror did not restore the root" }
            assertSame(identity, restored)
            assertSame(
                identity,
                checkNotNull(emptyPrimary.readAccountIdentity()) { "The restored root was not written back" },
            )

            val e2ee = bytes.isEndToEndEncryptionAvailable()
            assertEquals(listOf(e2ee), bytes.cloudRequests)
            writeEvidence(e2ee)
        }

    @Test fun keepingTheKeyOnThisDeviceNeverAsksForCloudBackup() =
        runBlocking {
            val mirror = BlockStoreIdentityKeyBackupStore(bytes) { false }
            mirror.writePhrase("ferry harbor lantern ${randomHex(4)}")
            mirror.reapplyCloudChoice()
            assertEquals(listOf(false, false), bytes.cloudRequests)
            assertNotNull(mirror.readPhrase())
        }

    @Test fun signingOutClearsTheBlockStoreCopy() =
        runBlocking {
            val mirror = BlockStoreIdentityKeyBackupStore(bytes)
            mirror.writePhrase("orchard tide compass ${randomHex(4)}")
            assertTrue(mirror.hasRootBackup())
            LayeredIdentityKeyBackupStore(MemoryIdentityKeyBackupStore(), mirror).clear()
            assertFalse(mirror.hasRootBackup())
            assertNull(mirror.readPhrase())
        }

    private fun assertSame(
        expected: AccountIdentityBackup,
        actual: AccountIdentityBackup,
    ) {
        assertEquals(expected.accountId, actual.accountId)
        assertArrayEquals(expected.key, actual.key)
        assertArrayEquals(expected.mediaKey, actual.mediaKey)
    }

    private fun writeEvidence(endToEndEncryption: Boolean) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val googleAccounts = AccountManager.get(context).getAccountsByType("com.google").size
        val screenLock = context.getSystemService(KeyguardManager::class.java).isDeviceSecure
        File(dir, "platform-key-backup/block-store--api${Build.VERSION.SDK_INT}.txt").apply {
            parentFile?.mkdirs()
            writeText(
                buildString {
                    appendLine("# Block Store on this managed device")
                    appendLine("round trip: passed")
                    appendLine("missing primary restored from Block Store: passed")
                    appendLine("end-to-end encryption available: $endToEndEncryption")
                    appendLine("cloud backup requested: ${bytes.cloudRequests}")
                    appendLine("Google accounts on device: $googleAccounts")
                    appendLine("secure screen lock: $screenLock")
                    appendLine()
                    appendLine("# Not verified here")
                    appendLine("Restore after uninstall or onto a new phone needs a Google account with Backup on.")
                },
            )
        }
    }

    private fun randomHex(bytes: Int): String = Random.nextBytes(bytes).joinToString("") { "%02x".format(it) }

    /** Block Store, with the cloud choice of every write kept so the test can check it. */
    private class RecordingBlockStoreBytes(
        private val delegate: BlockStoreBytes,
    ) : BlockStoreBytes by delegate {
        val cloudRequests = mutableListOf<Boolean>()

        override suspend fun write(
            key: String,
            bytes: ByteArray,
            backUpToCloud: Boolean,
        ) {
            cloudRequests += backUpToCloud
            delegate.write(key, bytes, backUpToCloud)
        }
    }

    /** The app-private copy, kept in memory so the test never touches the installed app's key files. */
    private class MemoryIdentityKeyBackupStore : IdentityKeyBackupStore {
        private var phrase: String? = null
        private var account: AccountIdentityBackup? = null

        override suspend fun readPhrase(): String? = phrase

        override suspend fun writePhrase(phrase: String) {
            this.phrase = phrase
            account = null
        }

        override suspend fun readAccountIdentity(): AccountIdentityBackup? = account

        override suspend fun writeAccountIdentity(identity: AccountIdentityBackup) {
            account = identity
            phrase = null
        }

        override suspend fun clear() {
            phrase = null
            account = null
        }
    }
}
