package app.logdate.server.identity

import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.beta.AccountBetaFeature
import app.logdate.server.beta.InMemoryAccountBetaGrantRepository
import app.logdate.server.config.RuntimeProfile
import app.logdate.server.database.PlcPublicationWrites
import app.logdate.server.database.PostgreSQLAccountBetaGrantRepository
import app.logdate.server.database.PostgreSQLAtprotoMigrationStateStore
import app.logdate.server.database.support.localTestPostgresDataSource
import app.logdate.server.database.support.withOwnPostgresDatabase
import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.flywaydb.core.Flyway
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcKeySupport
import studio.hypertext.atproto.plc.PlcEncoding
import studio.hypertext.atproto.plc.PlcOperations
import java.security.interfaces.ECPublicKey
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class PlcPublicationBetaAccessTest {
    private val serverRotationKey = generateDidKey()
    private val json = Json { encodeDefaults = true }

    @Test
    fun `opt-in publication config stays off by default and refuses unsafe overrides`() {
        assertNull(PlcPublicationOptInConfig.fromEnvironment({ null }, RuntimeProfile.PRODUCTION))
        assertNull(
            PlcPublicationOptInConfig.fromEnvironment(
                mapOf(PlcPublicationOptInConfig.ENABLED_ENV to "false")::get,
                RuntimeProfile.PRODUCTION,
            ),
        )

        val valid =
            mapOf(
                PlcPublicationOptInConfig.ENABLED_ENV to "true",
                PlcPublicationOptInConfig.ROTATION_KEY_ENV to serverRotationKey,
                PlcPublicationOptInConfig.DIRECTORY_URL_ENV to "https://plc.directory",
            )
        val parsed = assertNotNull(PlcPublicationOptInConfig.fromEnvironment(valid::get, RuntimeProfile.PRODUCTION))
        assertEquals("https://plc.directory", parsed.directoryUrl)
        assertEquals(serverRotationKey, parsed.serverRotationDidKey)

        // Production forbids plain HTTP loopback directory.
        assertFailsWith<IllegalArgumentException> {
            PlcPublicationOptInConfig.fromEnvironment(
                (valid + (PlcPublicationOptInConfig.DIRECTORY_URL_ENV to "http://127.0.0.1:4000"))::get,
                RuntimeProfile.PRODUCTION,
            )
        }
        // Bulk automatic publishing stays hard-blocked.
        assertFailsWith<IllegalArgumentException> {
            PlcPublicationOptInConfig.fromEnvironment(
                (valid + ("ATPROTO_PLC_PUBLISH_ENABLED" to "true"))::get,
                RuntimeProfile.PRODUCTION,
            )
        }
        // Rehearsal and production opt-in cannot both be enabled.
        assertFailsWith<IllegalArgumentException> {
            PlcPublicationOptInConfig.fromEnvironment(
                (valid + ("LOGDATE_PLC_PUBLICATION_REHEARSAL" to "true"))::get,
                RuntimeProfile.DEVELOPMENT,
            )
        }
        // Invalid rotation key rejected.
        assertFailsWith<IllegalArgumentException> {
            PlcPublicationOptInConfig.fromEnvironment(
                (valid + (PlcPublicationOptInConfig.ROTATION_KEY_ENV to "did:key:invalid"))::get,
                RuntimeProfile.PRODUCTION,
            )
        }
    }

    @Test
    fun `beta access service isolates grants per account and enforces expiry and revocation`() =
        runTest {
            var now = Instant.parse("2026-12-29T00:00:00Z")
            val clock =
                object : Clock {
                    override fun now(): Instant = now
                }
            val repo = InMemoryAccountBetaGrantRepository()
            val service = AccountBetaAccessService(repo, clock)
            val grantedAccount = Uuid.random()
            val otherAccount = Uuid.random()

            assertFalse(service.hasAccess(grantedAccount, AccountBetaFeature.ATPROTO_PLC_PUBLICATION))
            assertTrue(service.activeFeaturesFor(grantedAccount).isEmpty())

            service.grant(grantedAccount, AccountBetaFeature.ATPROTO_PLC_PUBLICATION, grantedBy = "ops")
            service.grant(
                grantedAccount,
                AccountBetaFeature.ATPROTO_EXTERNAL_PDS,
                grantedBy = "ops",
                expiresAt = now + 1.hours,
            )

            assertTrue(service.isPlcPublicationAllowed(grantedAccount, serverEnabled = true))
            assertFalse(service.isPlcPublicationAllowed(grantedAccount, serverEnabled = false))
            assertTrue(service.isExternalPdsAllowed(grantedAccount, serverEnabled = true))
            assertFalse(service.isSpacesV2Allowed(grantedAccount, serverEnabled = true))
            assertEquals(
                listOf(AccountBetaFeature.ATPROTO_EXTERNAL_PDS, AccountBetaFeature.ATPROTO_PLC_PUBLICATION),
                service.activeFeaturesFor(grantedAccount),
            )
            // Other account never sees or inherits grants.
            assertFalse(service.isPlcPublicationAllowed(otherAccount, serverEnabled = true))
            assertTrue(service.activeFeaturesFor(otherAccount).isEmpty())

            // Expiration stops external PDS grant without affecting non-expiring PLC grant.
            now += 61.minutes
            assertFalse(service.isExternalPdsAllowed(grantedAccount, serverEnabled = true))
            assertTrue(service.isPlcPublicationAllowed(grantedAccount, serverEnabled = true))

            // Revocation disables remaining grant.
            assertTrue(service.revoke(grantedAccount, AccountBetaFeature.ATPROTO_PLC_PUBLICATION))
            assertFalse(service.isPlcPublicationAllowed(grantedAccount, serverEnabled = true))
            assertFalse(service.revoke(grantedAccount, AccountBetaFeature.ATPROTO_PLC_PUBLICATION))
        }

    @Test
    fun `plc publication consent denies non-granted accounts without touching passkeys or writes`() =
        runTest {
            val signingKeyPair = EcKeySupport.generateKeyPair(EcCurve.P256)
            val signingMultibase = EcKeySupport.encodePublicKeyMultibase(signingKeyPair.public as ECPublicKey, EcCurve.P256)
            val signingDidKey = "did:key:$signingMultibase"
            val recoveryDidKey = generateDidKey()
            val unsignedGenesis =
                PlcOperations.atprotoGenesis(
                    handle = "beta.logdate.app",
                    pdsServiceEndpoint = "https://cloud.logdate.app",
                    signingKeyDidKey = signingDidKey,
                    rotationKeys = listOf(recoveryDidKey, serverRotationKey),
                )
            val genesisSig =
                Base64.getUrlEncoder().withoutPadding().encodeToString(
                    EcKeySupport.signSha256(signingKeyPair.private, EcCurve.P256, PlcEncoding.encodeUnsigned(unsignedGenesis)),
                )
            val genesis = unsignedGenesis.signed(genesisSig)
            val did = PlcEncoding.deriveDid(genesis)

            val grantedId = Uuid.random()
            val privateId = Uuid.random()
            val accounts: AccountRepository = InMemoryAccountRepository()
            accounts.create(
                Account(
                    id = grantedId,
                    username = "beta",
                    displayName = "Beta",
                    did = did.toString(),
                    handle = "beta.logdate.app",
                    signingKeyPublic = signingMultibase,
                    plcRecoveryDidKey = recoveryDidKey,
                    createdAt = Clock.System.now(),
                ),
            )
            accounts.create(
                Account(
                    id = privateId,
                    username = "private",
                    displayName = "Private",
                    did = did.toString(),
                    handle = "private.logdate.app",
                    signingKeyPublic = signingMultibase,
                    plcRecoveryDidKey = recoveryDidKey,
                    createdAt = Clock.System.now(),
                ),
            )
            val hostedOps = InMemoryHostedPlcOperationRepository()
            hostedOps.save(
                StoredHostedPlcOperation(
                    id = Uuid.random(),
                    accountId = grantedId,
                    did = did.toString(),
                    cid = PlcEncoding.operationCid(genesis),
                    operationType = genesis.type,
                    operationJson = json.encodeToString(genesis),
                ),
            )
            val writes = mockk<PlcPublicationWrites>()
            coEvery { writes.readActiveState(grantedId, did.toString()) } returns null
            val passkeys = mockk<PlcPublicationPasskey>()
            val signingKeys = mockk<SigningKeyService>()
            val betaAccess = AccountBetaAccessService(InMemoryAccountBetaGrantRepository())
            betaAccess.grant(grantedId, AccountBetaFeature.ATPROTO_PLC_PUBLICATION, grantedBy = "ops")

            val consent =
                PlcPublicationConsent(
                    accounts = accounts,
                    hostedOperations = hostedOps,
                    writes = writes,
                    passkeys = passkeys,
                    pdsEndpoint = "https://cloud.logdate.app",
                    serverRotationDidKey = serverRotationKey,
                    signingKeys = signingKeys,
                    betaAccess = betaAccess,
                )

            // Granted account can check its status.
            assertEquals(PlcPublicationStatus("beta.logdate.app", PlcUsernameState.Private), consent.status(grantedId))
            // Non-granted account gets clean null / false without invoking writes or passkeys.
            assertNull(consent.status(privateId))
            assertNull(consent.begin(privateId))
            assertFalse(
                consent.authorize(
                    privateId,
                    Uuid.random(),
                    "challenge",
                    PasskeyAuthenticationResponse("id", "raw", AuthenticatorAssertionResponse("c", "a", "s", null)),
                ),
            )
            coVerify(exactly = 0) { writes.saveReview(privateId, any(), any(), any(), any()) }
            coVerify(exactly = 0) { passkeys.verify(privateId, any(), any(), any()) }
        }

    @Test
    fun `postgresql beta grants and migration state persist across connections and isolate accounts`() =
        withOwnPostgresDatabase("beta_grants_") { url ->
            localTestPostgresDataSource(url).use { source ->
                Flyway
                    .configure()
                    .dataSource(source)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate()

                val accountA = Uuid.random()
                val accountB = Uuid.random()
                source.connection.use { connection ->
                    connection.autoCommit = true
                    connection.createStatement().use { statement ->
                        statement.execute(
                            "INSERT INTO accounts(id, username, display_name, created_at) VALUES ('$accountA', 'alpha', 'Alpha', now())",
                        )
                        statement.execute(
                            "INSERT INTO accounts(id, username, display_name, created_at) VALUES ('$accountB', 'bravo', 'Bravo', now())",
                        )
                    }
                }

                val betaRepo = PostgreSQLAccountBetaGrantRepository(source)
                val migrationStore = PostgreSQLAtprotoMigrationStateStore(source)
                runTest {
                    val now = Clock.System.now()
                    betaRepo.grant(accountA, AccountBetaFeature.ATPROTO_PLC_PUBLICATION, grantedBy = "admin", now = now)
                    betaRepo.grant(
                        accountA,
                        AccountBetaFeature.ATPROTO_EXTERNAL_PDS,
                        grantedBy = "admin",
                        expiresAt = now - 1.minutes,
                        now = now,
                    )
                    assertEquals(setOf(AccountBetaFeature.ATPROTO_PLC_PUBLICATION), betaRepo.listActiveFeatures(accountA, now))
                    assertTrue(betaRepo.listActiveFeatures(accountB, now).isEmpty())
                    assertTrue(betaRepo.revoke(accountA, AccountBetaFeature.ATPROTO_PLC_PUBLICATION, now = now))
                    assertTrue(betaRepo.listActiveFeatures(accountA, now).isEmpty())

                    // Migration state defaults to activated and toggles cleanly without mutating accounts.is_active.
                    assertTrue(migrationStore.get(accountA).activated)
                    assertFalse(migrationStore.deactivate(accountA, deleteAfter = now + 24.hours, now = now).activated)
                    assertFalse(migrationStore.get(accountA).activated)
                    assertTrue(migrationStore.get(accountB).activated)
                    assertTrue(migrationStore.activate(accountA, now = now).activated)
                }

                source.connection.use { connection ->
                    connection.createStatement().use { statement ->
                        statement.executeQuery("SELECT is_active FROM accounts WHERE id = '$accountA'").use { rows ->
                            assertTrue(rows.next())
                            assertTrue(rows.getBoolean("is_active"))
                        }
                    }
                }
            }
        }

    private fun generateDidKey(): String {
        val kp = EcKeySupport.generateKeyPair(EcCurve.P256)
        return "did:key:" + EcKeySupport.encodePublicKeyMultibase(kp.public as ECPublicKey, EcCurve.P256)
    }
}
