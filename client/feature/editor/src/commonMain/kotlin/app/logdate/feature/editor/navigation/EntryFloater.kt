package app.logdate.feature.editor.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.SharedFlow
import kotlin.uuid.Uuid

/**
 * Moves an entry in progress out of the app into its own floating window, where the platform has
 * one (an Android bubble). The floating window is a separate new-entry window that reopens the same
 * draft, whatever mode it is in: writing, voice, photo or video.
 *
 * Provided through [LocalEntryFloater] by the main app window while floating is available; null
 * inside the floating window itself and on platforms without one.
 */
interface EntryFloater {
    /** Each draft as it moves into a floating window. An editor showing that draft leaves. */
    val floated: SharedFlow<Uuid>

    /**
     * Floats [draftId], or an empty new entry that opens in [launchMode] when it is null. Returns
     * false when it could not be opened at all.
     */
    fun float(
        draftId: Uuid?,
        launchMode: EditorLaunchMode = EditorLaunchMode.Default,
    ): Boolean
}

val LocalEntryFloater = staticCompositionLocalOf<EntryFloater?> { null }
