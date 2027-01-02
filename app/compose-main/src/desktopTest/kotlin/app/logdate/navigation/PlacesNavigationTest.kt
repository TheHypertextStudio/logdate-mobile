package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.logdate.client.ui.navigation.LocationTimelineDayRoute
import app.logdate.client.ui.navigation.LocationTimelineRoute
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.rewind.navigation.RewindDetailRoute
import app.logdate.ui.navigation.hasViewModelsPerVisit
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class PlacesNavigationTest {
    @Test
    fun disabledPlacesDeepLinkReturnsToHome() {
        assertNull(placesNavigationTarget(LocationTimelineRoute, enabled = null))
        assertEquals(HomeRoute, placesNavigationTarget(LocationTimelineRoute, enabled = false))
        assertEquals(LocationTimelineRoute, placesNavigationTarget(LocationTimelineRoute, enabled = true))
    }

    @Test
    fun disablingPlacesRemovesRestoredRoutesUnderSettings() {
        val settings = SettingsRoute()
        assertEquals(listOf(HomeRoute, settings), placesBackStack(listOf(HomeRoute, LocationTimelineRoute, settings), false))
        assertEquals(listOf(HomeRoute), placesBackStack(listOf(LocationTimelineRoute), false))
        assertEquals(listOf(HomeRoute, settings), placesBackStack(listOf(LocationTimelineRoute, settings), false))
    }

    @Test
    fun secondaryBrowseActionsExistOnlyAfterOptInLoads() {
        val settings = SettingsRoute()
        val stack = mutableListOf<androidx.navigation3.runtime.NavKey>(HomeRoute, settings)
        assertNull(placesLocationAction(null, stack))
        assertNull(placesLocationAction(false, stack))
        requireNotNull(placesLocationAction(true, stack)).invoke()
        assertEquals(listOf(HomeRoute, settings, LocationTimelineRoute), stack)
        assertEquals(listOf(HomeRoute, settings), placesBackStack(stack, false))
    }

    @Test
    fun rewindAndOtherDestinationsStayAvailable() {
        val rewind = RewindDetailRoute(Uuid.random())
        val stack = listOf(HomeRoute, rewind)
        assertEquals(rewind, placesNavigationTarget(rewind, false))
        assertEquals(stack, placesBackStack(stack, false))
        assertEquals(listOf(LocationTimelineRoute), placesBackStack(listOf(LocationTimelineRoute), true))
    }

    @Test
    fun eachOpeningOfPlacesStartsWithItsOwnHistoryState() {
        val entries = entryProvider<NavKey> { locationTimelineEntry(placesEnabled = true, onAddMemory = {}, onOpenNote = {}) }
        assertTrue(
            entries(LocationTimelineRoute).hasViewModelsPerVisit(),
            "Reopening Places must not show the visit detail left open on the last visit",
        )
        assertTrue(
            entries(LocationTimelineDayRoute("2026-12-01")).hasViewModelsPerVisit(),
            "Opening Places for a past day must use its own history state",
        )
    }

    @Test
    fun openingPlacesFromAPastDayCarriesThatDateAndRespectsTheFlag() {
        val day = LocalDate(2026, 12, 1)
        val dayRoute = LocationTimelineDayRoute(day.toString())
        val stack = mutableListOf<NavKey>(HomeRoute)
        assertNull(placesLocationAction(null, stack, day))
        assertNull(placesLocationAction(false, stack, day))
        requireNotNull(placesLocationAction(true, stack, day)).invoke()
        assertEquals(listOf(HomeRoute, dayRoute), stack)
        assertEquals(HomeRoute, placesNavigationTarget(dayRoute, enabled = false))
        assertEquals(dayRoute, placesNavigationTarget(dayRoute, enabled = true))
        assertEquals(listOf(HomeRoute), placesBackStack(stack, enabled = false))
    }
}
