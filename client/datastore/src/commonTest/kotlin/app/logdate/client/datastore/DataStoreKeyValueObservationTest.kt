package app.logdate.client.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreKeyValueObservationTest {
    @Test
    fun `observers ignore writes to unrelated keys`() =
        runTest {
            val state = MutableStateFlow<Preferences>(emptyPreferences())
            val store =
                object : DataStore<Preferences> {
                    override val data: Flow<Preferences> = state

                    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                        transform(state.value).also { state.value = it }
                }
            val storage = DataStoreKeyValueStorage(store)
            val strings = mutableListOf<String?>()
            val booleans = mutableListOf<Boolean>()
            val ints = mutableListOf<Int>()
            val longs = mutableListOf<Long>()
            val floats = mutableListOf<Float>()

            val jobs =
                listOf(
                    launch { storage.observeString("name").toList(strings) },
                    launch { storage.observeBoolean("flag", false).toList(booleans) },
                    launch { storage.observeInt("count", 0).toList(ints) },
                    launch { storage.observeLong("time", 0L).toList(longs) },
                    launch { storage.observeFloat("ratio", 0f).toList(floats) },
                )
            runCurrent()

            state.value = preferencesOf(stringPreferencesKey("unrelated") to "one")
            runCurrent()
            state.value = preferencesOf(stringPreferencesKey("unrelated") to "two")
            runCurrent()

            state.value =
                preferencesOf(
                    stringPreferencesKey("name") to "LogDate",
                    booleanPreferencesKey("flag") to true,
                    intPreferencesKey("count") to 3,
                    longPreferencesKey("time") to 9L,
                    floatPreferencesKey("ratio") to 1.5f,
                )
            runCurrent()

            jobs.forEach { it.cancel() }

            assertEquals(listOf(null, "LogDate"), strings)
            assertEquals(listOf(false, true), booleans)
            assertEquals(listOf(0, 3), ints)
            assertEquals(listOf(0L, 9L), longs)
            assertEquals(listOf(0f, 1.5f), floats)
        }
}
