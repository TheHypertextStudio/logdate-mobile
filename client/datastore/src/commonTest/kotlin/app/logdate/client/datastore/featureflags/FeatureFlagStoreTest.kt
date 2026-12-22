package app.logdate.client.datastore.featureflags

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.di.commonDatastoreModule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeatureFlagStoreTest {
    private val preferences = TestPreferencesDataStore()
    private val store = DataStoreFeatureFlagStore(preferences)

    @Test
    fun `Places browsing uses only its saved opt-in and preserves other preferences`() =
        runTest {
            val placesKey = booleanPreferencesKey("places_beta_enabled")
            val legacyHistoryKey = booleanPreferencesKey("human_location_history_enabled")
            val storedChoices = listOf<Boolean?>(null, false, true)
            storedChoices.forEach { placesChoice ->
                storedChoices.forEach { legacyHistoryChoice ->
                    val preferences = TestPreferencesDataStore()
                    preferences.updateData {
                        mutablePreferencesOf(
                            booleanPreferencesKey("developer_mode_enabled") to false,
                            booleanPreferencesKey("location_background_tracking_enabled") to true,
                            longPreferencesKey("location_tracking_interval_minutes") to 7L,
                            stringPreferencesKey("location_capture_mode") to "ACTIVE",
                        ).apply {
                            placesChoice?.let { this[placesKey] = it }
                            legacyHistoryChoice?.let { this[legacyHistoryKey] = it }
                        }
                    }
                    val snapshot = preferences.data.first().asMap()
                    val store = DataStoreFeatureFlagStore(preferences)
                    val case = "Places=$placesChoice, legacy history=$legacyHistoryChoice"

                    assertEquals(placesChoice == true, store.isEnabled(FeatureFlag.PLACES_BETA), case)
                    assertEquals(legacyHistoryChoice ?: true, store.isEnabled(FeatureFlag.HUMAN_LOCATION_HISTORY), case)
                    assertEquals(snapshot, preferences.data.first().asMap(), "Reading must preserve $case")

                    listOf(true, false).forEach { enabled ->
                        store.setEnabled(FeatureFlag.PLACES_BETA, enabled)

                        assertEquals(enabled, store.isEnabled(FeatureFlag.PLACES_BETA), case)
                        assertEquals(
                            snapshot.filterKeys { it != placesKey },
                            preferences.data
                                .first()
                                .asMap()
                                .filterKeys { it != placesKey },
                            "Changing browsing must preserve all other preferences: $case",
                        )
                    }
                }
            }
        }

    @Test
    fun `the phone build default enables Quiet Save without changing the user preference`() =
        runTest {
            val app =
                koinApplication {
                    modules(
                        commonDatastoreModule,
                        module {
                            single<DataStore<Preferences>>(named("mainDataStore")) { preferences }
                            single(named("quietSaveDefault")) { true }
                        },
                    )
                }
            try {
                val internalStore = app.koin.get<FeatureFlagStore>()
                assertTrue(internalStore.isEnabled(FeatureFlag.QUIET_SAVE))
                assertFalse(store.isEnabled(FeatureFlag.QUIET_SAVE), "Platforms without Quiet Save keep it off")
                val settings = LogdatePreferencesDataSource(preferences)
                settings.setQuietSaveEnabled(false)
                assertTrue(internalStore.isEnabled(FeatureFlag.QUIET_SAVE))
                assertFalse(settings.observeQuietSaveEnabled().first())
                internalStore.setEnabled(FeatureFlag.QUIET_SAVE, false)
                assertFalse(internalStore.isEnabled(FeatureFlag.QUIET_SAVE))
            } finally {
                app.close()
            }
        }

    @Test
    fun `connected assistants stays unavailable with unset stored and default enabled preferences`() =
        runTest {
            val flag = FeatureFlag.entries.single { it.key == "connected_assistants_enabled" }
            assertFalse(flag.defaultEnabled)
            assertFalse(flag.availableForLaunch)
            assertFalse(store.isEnabled(flag))

            preferences.updateData { it.toMutablePreferences().apply { this[booleanPreferencesKey(flag.key)] = true } }
            val internalStore = DataStoreFeatureFlagStore(preferences, defaultOverrides = mapOf(flag to true))

            assertFalse(store.isEnabled(flag))
            assertFalse(internalStore.isEnabled(flag))
        }

    @Test
    fun `every flag that is not available for launch reports off even when its stored preference is on`() =
        runTest {
            val deferred = FeatureFlag.entries.filterNot { it.availableForLaunch }
            assertTrue(deferred.isNotEmpty())
            val overrides = deferred.associateWith { true }
            val internalStore = DataStoreFeatureFlagStore(preferences, defaultOverrides = overrides)

            deferred.forEach { flag ->
                assertFalse(store.isEnabled(flag), "${flag.key} with nothing stored")
                preferences.updateData { it.toMutablePreferences().apply { this[booleanPreferencesKey(flag.key)] = true } }
                assertFalse(store.isEnabled(flag), "${flag.key} with a stored preference of on")
                assertFalse(internalStore.isEnabled(flag), "${flag.key} with a default override of on")
            }
        }

    @Test
    fun `an unset flag uses its declared default`() =
        runTest {
            assertTrue(store.isEnabled(FeatureFlag.LIBRARY))
            assertFalse(store.isEnabled(FeatureFlag.EVENTS))
            assertFalse(store.isEnabled(FeatureFlag.PEOPLE))
            assertTrue(store.isEnabled(FeatureFlag.JOURNAL_MERGE))
            assertFalse(store.isEnabled(FeatureFlag.ADAPTIVE_SEARCH))
        }

    @Test
    fun `adaptive search can be turned on and back off`() =
        runTest {
            store.setEnabled(FeatureFlag.ADAPTIVE_SEARCH, true)
            assertTrue(store.isEnabled(FeatureFlag.ADAPTIVE_SEARCH))

            store.setEnabled(FeatureFlag.ADAPTIVE_SEARCH, false)
            assertFalse(store.isEnabled(FeatureFlag.ADAPTIVE_SEARCH))
        }

    @Test
    fun `internal watch default applies only to an unset watch flag`() =
        runTest {
            val internalStore =
                DataStoreFeatureFlagStore(
                    preferences,
                    defaultOverrides = mapOf(FeatureFlag.WATCH_EXPERIENCE_V2 to true),
                )

            assertTrue(internalStore.isEnabled(FeatureFlag.WATCH_EXPERIENCE_V2))
            assertFalse(internalStore.isEnabled(FeatureFlag.EVENTS))

            internalStore.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, false)

            assertFalse(internalStore.isEnabled(FeatureFlag.WATCH_EXPERIENCE_V2))
            assertEquals(false, preferences.data.first()[booleanPreferencesKey(FeatureFlag.WATCH_EXPERIENCE_V2.key)])
        }

    @Test
    fun `switching an internal watch flag back to its effective default clears the override`() =
        runTest {
            val internalStore =
                DataStoreFeatureFlagStore(
                    preferences,
                    defaultOverrides = mapOf(FeatureFlag.WATCH_EXPERIENCE_V2 to true),
                )
            internalStore.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, false)
            internalStore.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, true)

            assertNull(preferences.data.first()[booleanPreferencesKey(FeatureFlag.WATCH_EXPERIENCE_V2.key)])
            assertTrue(internalStore.isEnabled(FeatureFlag.WATCH_EXPERIENCE_V2))
        }

    @Test
    fun `Home workspace is enabled unless explicitly disabled`() =
        runTest {
            assertTrue(store.isEnabled(FeatureFlag.HOME_WORKSPACE_V2))

            store.setEnabled(FeatureFlag.HOME_WORKSPACE_V2, enabled = false)

            assertFalse(store.isEnabled(FeatureFlag.HOME_WORKSPACE_V2))
        }

    @Test
    fun `journal merge is enabled unless explicitly disabled`() =
        runTest {
            assertTrue(store.isEnabled(FeatureFlag.JOURNAL_MERGE))

            store.setEnabled(FeatureFlag.JOURNAL_MERGE, enabled = false)

            assertFalse(store.isEnabled(FeatureFlag.JOURNAL_MERGE))
        }

    @Test
    fun `setting a flag persists it and overrides the default`() =
        runTest {
            store.setEnabled(FeatureFlag.LIBRARY, enabled = false)
            store.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled = true)

            assertFalse(store.isEnabled(FeatureFlag.LIBRARY))
            assertTrue(store.isEnabled(FeatureFlag.WATCH_EXPERIENCE_V2))
        }

    @Test
    fun `setting a flag to a value other than its default stores that value`() =
        runTest {
            store.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled = true)
            store.setEnabled(FeatureFlag.JOURNAL_MERGE, enabled = false)

            val stored = preferences.data.first()

            assertEquals(true, stored[booleanPreferencesKey("watch_experience_v2_enabled")])
            assertEquals(false, stored[booleanPreferencesKey("journal_merge_enabled")])
        }

    /**
     * A flag switched back to its default has no value of its own. A stored value is read before the
     * default, so one left behind would keep deciding the flag after the default changes, and a flag
     * that is on by default is no longer listed in Labs to switch it back.
     */
    @Test
    fun `setting a flag to its default clears the stored value`() =
        runTest {
            store.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled = true)
            store.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled = false)

            val stored = preferences.data.first()[booleanPreferencesKey("watch_experience_v2_enabled")]

            assertNull(stored, "a stored false would keep the flag off if its default turned on")
            assertFalse(store.isEnabled(FeatureFlag.WATCH_EXPERIENCE_V2))
        }

    @Test
    fun `setting a flag that is on by default back to on clears the stored value`() =
        runTest {
            store.setEnabled(FeatureFlag.JOURNAL_MERGE, enabled = false)
            store.setEnabled(FeatureFlag.JOURNAL_MERGE, enabled = true)

            val stored = preferences.data.first()[booleanPreferencesKey("journal_merge_enabled")]

            assertNull(stored)
            assertTrue(store.isEnabled(FeatureFlag.JOURNAL_MERGE))
        }

    @Test
    fun `setting a flag to its default when nothing is stored stores nothing`() =
        runTest {
            store.setEnabled(FeatureFlag.WATCH_EXPERIENCE_V2, enabled = false)
            store.setEnabled(FeatureFlag.LIBRARY, enabled = true)

            val stored = preferences.data.first()

            assertTrue(stored.asMap().isEmpty())
        }

    @Test
    fun `observing a flag emits its current value`() =
        runTest {
            assertTrue(store.observe(FeatureFlag.LIBRARY).first())

            store.setEnabled(FeatureFlag.LIBRARY, enabled = false)

            assertFalse(store.observe(FeatureFlag.LIBRARY).first())
        }

    @Test
    fun `deferred features stay unavailable even with an old enabled preference`() =
        runTest {
            val dataSource = LogdatePreferencesDataSource(preferences)
            store.setEnabled(FeatureFlag.EVENTS, enabled = true)

            assertFalse(store.isEnabled(FeatureFlag.EVENTS))
            assertFalse(dataSource.observeEventsEnabled().first())
        }

    @Test
    fun `People starts off and turns on and back off when set`() =
        runTest {
            assertTrue(FeatureFlag.PEOPLE.availableForLaunch)
            assertFalse(FeatureFlag.PEOPLE.defaultEnabled)
            assertFalse(store.isEnabled(FeatureFlag.PEOPLE))

            store.setEnabled(FeatureFlag.PEOPLE, enabled = true)
            assertTrue(store.isEnabled(FeatureFlag.PEOPLE))

            store.setEnabled(FeatureFlag.PEOPLE, enabled = false)
            assertFalse(store.isEnabled(FeatureFlag.PEOPLE))
        }

    @Test
    fun `an installation that already stored People as on stays on`() =
        runTest {
            preferences.updateData { it.toMutablePreferences().apply { this[booleanPreferencesKey("people_enabled")] = true } }

            assertTrue(store.isEnabled(FeatureFlag.PEOPLE))
        }

    @Test
    fun `stickers are off on a fresh install`() =
        runTest {
            assertEquals("stickers_enabled", FeatureFlag.STICKERS.key)
            assertFalse(FeatureFlag.STICKERS.defaultEnabled)
            assertTrue(FeatureFlag.STICKERS.availableForLaunch)
            assertFalse(store.isEnabled(FeatureFlag.STICKERS))
        }

    @Test
    fun `stickers turn on when the preference is set for dogfooding`() =
        runTest {
            store.setEnabled(FeatureFlag.STICKERS, enabled = true)

            assertTrue(store.isEnabled(FeatureFlag.STICKERS))
            assertTrue(store.observe(FeatureFlag.STICKERS).first())
        }

    @Test
    fun `a build can turn stickers on by default and Labs can still turn them off`() =
        runTest {
            val app =
                koinApplication {
                    modules(
                        commonDatastoreModule,
                        module {
                            single<DataStore<Preferences>>(named("mainDataStore")) { preferences }
                            single(named("stickersDefault")) { true }
                        },
                    )
                }
            try {
                val testBuildStore = app.koin.get<FeatureFlagStore>()
                assertTrue(testBuildStore.isEnabled(FeatureFlag.STICKERS))
                testBuildStore.setEnabled(FeatureFlag.STICKERS, false)
                assertFalse(testBuildStore.isEnabled(FeatureFlag.STICKERS))
            } finally {
                app.close()
            }
        }

    @Test
    fun `OS integration surfaces stay off until they are turned on`() =
        runTest {
            val surfaces =
                listOf(
                    FeatureFlag.APP_FUNCTIONS,
                    FeatureFlag.EDITOR_HANDOFF,
                )
            surfaces.forEach { flag -> assertFalse(store.isEnabled(flag), "$flag should default off") }

            surfaces.forEach { flag -> store.setEnabled(flag, enabled = true) }

            surfaces.forEach { flag -> assertTrue(store.isEnabled(flag), "$flag should turn on") }
        }

    @Test
    fun `OS integration surfaces that shipped are on until they are turned off`() =
        runTest {
            val shipped =
                listOf(
                    FeatureFlag.RECORDING_BUBBLE,
                    FeatureFlag.LOCK_SCREEN_CAPTURE_WIDGET,
                    FeatureFlag.NOTIFICATION_QUICK_REPLY,
                    FeatureFlag.LIVE_UPDATES,
                    FeatureFlag.QUICK_SETTINGS_TILES,
                )
            shipped.forEach { flag -> assertTrue(store.isEnabled(flag), "$flag should default on") }

            shipped.forEach { flag -> store.setEnabled(flag, enabled = false) }

            shipped.forEach { flag -> assertFalse(store.isEnabled(flag), "$flag should turn off") }
        }

    @Test
    fun `every flag has its own storage key`() {
        val keys = FeatureFlag.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `a flag is stored under its declared key`() =
        runTest {
            store.setEnabled(FeatureFlag.LIBRARY, enabled = false)

            val stored = preferences.data.first()[booleanPreferencesKey("library_enabled")]

            assertEquals(false, stored)
        }

    /**
     * Library and Events predate this type and are also read through their own accessors on
     * [LogdatePreferencesDataSource]. Both paths have to agree, or a feature is on according to
     * one caller and off according to another.
     */
    @Test
    fun `shares storage with the existing feature accessors`() =
        runTest {
            val dataSource = LogdatePreferencesDataSource(preferences)

            store.setEnabled(FeatureFlag.LIBRARY, enabled = false)
            assertFalse(dataSource.observeLibraryEnabled().first())

            dataSource.setLibraryEnabled(true)
            assertTrue(store.isEnabled(FeatureFlag.LIBRARY))
        }

    /**
     * The defaults declared on the flags have to match what the existing accessors already return,
     * otherwise introducing the registry silently changes what a feature does on a fresh install.
     */
    @Test
    fun `declared defaults match the existing accessors`() =
        runTest {
            val dataSource = LogdatePreferencesDataSource(preferences)

            assertEquals(dataSource.observeLibraryEnabled().first(), FeatureFlag.LIBRARY.defaultEnabled)
            assertEquals(dataSource.observeEventsEnabled().first(), FeatureFlag.EVENTS.defaultEnabled)
        }

    @Test
    fun `every flag owns a distinct key`() {
        val keys = FeatureFlag.entries.map { it.key }

        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `the watch experience flag starts off and can be turned on`() =
        runTest {
            val flag = FeatureFlag.entries.single { it.key == "watch_experience_v2_enabled" }

            assertFalse(store.isEnabled(flag))

            store.setEnabled(flag, enabled = true)

            assertTrue(store.isEnabled(flag), "testers turn this flag on in release builds")
        }
}

private class TestPreferencesDataStore : DataStore<Preferences> {
    private val preferencesFlow = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = preferencesFlow

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        val updatedPreferences = transform(preferencesFlow.value)
        preferencesFlow.value = updatedPreferences
        return updatedPreferences
    }
}
