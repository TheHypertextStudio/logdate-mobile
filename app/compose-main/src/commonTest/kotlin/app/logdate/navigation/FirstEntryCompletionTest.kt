package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.onboarding.navigation.AccountCreation
import app.logdate.feature.onboarding.navigation.AfterFirstEntry
import app.logdate.feature.onboarding.navigation.OnboardingStart
import kotlin.test.Test
import kotlin.test.assertEquals

class FirstEntryCompletionTest {
    private val editor = EntryEditorRoute(firstEntry = true)

    @Test
    fun `saving the first entry continues onboarding instead of opening Home`() {
        val backStack = mutableListOf<NavKey>(OnboardingStart, editor)
        backStack.completeFirstEntry(editor)
        assertEquals(listOf<NavKey>(AfterFirstEntry), backStack)
    }

    @Test
    fun `saving the themed first entry continues onboarding without the opening below it`() {
        val backStack = mutableListOf<NavKey>(OnboardingStart, OnboardingFirstEntryRoute)
        backStack.completeFirstEntry()
        assertEquals(listOf<NavKey>(AfterFirstEntry), backStack)
    }

    @Test
    fun `the hand-off is replaced by the next step so Back never returns to it`() {
        val backStack = mutableListOf<NavKey>(AfterFirstEntry)
        backStack.replaceTop(AccountCreation)
        assertEquals(listOf<NavKey>(AccountCreation), backStack)
    }
}
