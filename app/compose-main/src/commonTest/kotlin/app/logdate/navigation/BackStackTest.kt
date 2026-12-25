package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.editor.navigation.EntryEditorRoute
import kotlin.test.Test
import kotlin.test.assertEquals

class BackStackTest {
    @Test
    fun `going back leaves the page on top`() {
        val backStack = mutableListOf<NavKey>(HomeRoute, EntryEditorRoute())
        backStack.goBack()
        assertEquals(listOf<NavKey>(HomeRoute), backStack)
    }

    @Test
    fun `going back twice at once keeps Home`() {
        val backStack = mutableListOf<NavKey>(HomeRoute, EntryEditorRoute())
        backStack.goBack()
        backStack.goBack()
        assertEquals(listOf<NavKey>(HomeRoute), backStack)
    }
}
