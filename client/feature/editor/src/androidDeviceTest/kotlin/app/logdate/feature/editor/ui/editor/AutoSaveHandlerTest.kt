package app.logdate.feature.editor.ui.editor

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.logdate.client.text.toUiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Tests for the rememberAutoSaveHandler and rememberEditorAutoSave functions.
 */
class AutoSaveHandlerTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `auto save state has correct initial values`() {
        composeTestRule.setContent {
            val autoSaveState =
                rememberAutoSaveHandler(
                    content = "Test content",
                    onSave = { _: String -> true },
                    hasContentChanged = { _, _ -> false },
                )

            LaunchedEffect(Unit) {
                // Verify initial state
                assertEquals(AutoSaveStatus.IDLE, autoSaveState.status)
                assertNull(autoSaveState.lastSavedTimestamp)
                assertNull(autoSaveState.error)
                assertEquals(0, autoSaveState.saveAttempts)
            }
        }
    }

    @Test
    fun `editor auto save detects changes`() {
        var saveCount = 0
        var lastSavedState: EditorState? = null

        composeTestRule.setContent {
            // Set up initial state
            val initialBlock = TextBlockUiState(content = "Initial content")
            val editorState =
                remember {
                    mutableStateOf(
                        EditorState(
                            blocks = listOf(initialBlock),
                            isModified = false,
                        ),
                    )
                }

            // Create auto-save handler
            rememberEditorAutoSave(
                editorState = editorState.value,
                onAutoSave = { state ->
                    saveCount++
                    lastSavedState = state
                    true
                },
            )

            // Test behavior when state changes
            LaunchedEffect(Unit) {
                // First update - should trigger save because isModified = true
                val updatedBlock = initialBlock.copy(content = "Updated content")
                editorState.value =
                    editorState.value.copy(
                        blocks = listOf(updatedBlock),
                        isModified = true,
                    )
            }
        }

        // Run the test and advance time to allow debounce to complete
        composeTestRule.mainClock.advanceTimeBy(3000) // 3 seconds

        // Verify save was triggered
        assertEquals(1, saveCount)
        assertNotNull(lastSavedState)
        val savedBlock = lastSavedState?.blocks?.firstOrNull() as? TextBlockUiState
        assertNotNull(savedBlock)
        assertEquals("Updated content", savedBlock!!.content)
    }

    @Test
    fun `content change detection`() {
        var saveCount = 0

        composeTestRule.setContent {
            // Create two states with the same content but different modified flags
            val unmodifiedState =
                remember {
                    mutableStateOf(
                        EditorState(
                            blocks = listOf(TextBlockUiState(content = "Test content")),
                            isModified = false,
                        ),
                    )
                }

            val modifiedState =
                remember {
                    mutableStateOf(
                        EditorState(
                            blocks = listOf(TextBlockUiState(content = "Test content")),
                            isModified = true,
                        ),
                    )
                }

            // Test unmodified state
            rememberEditorAutoSave(
                editorState = unmodifiedState.value,
                onAutoSave = {
                    saveCount++
                    true
                },
            )

            // Test modified state (should trigger save)
            rememberEditorAutoSave(
                editorState = modifiedState.value,
                onAutoSave = {
                    saveCount++
                    true
                },
            )
        }

        // Run the test and advance time to allow debounce to complete
        composeTestRule.mainClock.advanceTimeBy(3000)

        // Only the modified state should trigger a save
        assertEquals(1, saveCount)
    }

    @Test
    fun `disabling prevents auto save`() {
        var saveCount = 0

        composeTestRule.setContent {
            // Create a state that would normally trigger save
            val state =
                remember {
                    mutableStateOf(
                        EditorState(
                            blocks = listOf(TextBlockUiState(content = "Test content")),
                            isModified = true,
                        ),
                    )
                }

            // But disable auto-save
            rememberEditorAutoSave(
                editorState = state.value,
                onAutoSave = {
                    saveCount++
                    true
                },
                enabled = false,
            )
        }

        // Run the test and advance time
        composeTestRule.mainClock.advanceTimeBy(3000)

        // No saves should have occurred
        assertEquals(0, saveCount)
    }

    @Test
    fun `same content is not reported as changed after save`() {
        var saveCount = 0

        composeTestRule.setContent {
            val editorState =
                remember {
                    mutableStateOf(
                        EditorState(
                            blocks = listOf(TextBlockUiState(content = "Stable content")),
                            isModified = true,
                        ),
                    )
                }

            rememberEditorAutoSave(
                editorState = editorState.value,
                onAutoSave = {
                    saveCount++
                    true
                },
                debounceMs = 100,
                backupIntervalMs = 10_000,
            )

            LaunchedEffect(saveCount) {
                if (saveCount == 1) {
                    editorState.value =
                        editorState.value.copy(
                            isModified = true,
                            errorMessage = "recompose without content changes".toUiText(),
                        )
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(500)

        assertEquals(1, saveCount)
    }
}
