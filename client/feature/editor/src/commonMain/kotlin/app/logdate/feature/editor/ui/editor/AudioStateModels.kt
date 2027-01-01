package app.logdate.feature.editor.ui.editor

/**
 * Represents the possible recording states of an audio block
 */
enum class RecordingState {
    /** No recording in progress or completed */
    INACTIVE,

    /** Currently recording audio */
    RECORDING,

    /** Recording paused but not finalized */
    PAUSED,

    /** Recording completed and saved */
    COMPLETED,

    /** Recording in process of being saved */
    PROCESSING,
}

// Extension functions for AudioBlockUiState from EntryBlockUiState.kt

/**
 * Returns the recording state based on whether the block has a saved audio URI.
 */
val AudioBlockUiState.recordingState: RecordingState
    get() = if (hasContent()) RecordingState.COMPLETED else RecordingState.INACTIVE
