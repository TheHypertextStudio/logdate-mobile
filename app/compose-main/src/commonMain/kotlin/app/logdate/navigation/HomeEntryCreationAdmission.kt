package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.ui.creation.EntryCreationLauncher
import app.logdate.ui.creation.EntryCreationShape

internal fun MutableList<NavKey>.tryLaunchHomeEditor(
    sourceId: String?,
    sourceShape: EntryCreationShape = EntryCreationShape.Large,
): Boolean {
    io.github.aakira.napier.Napier
        .i("TAPTRACE create reached navigation, stack=$this")
    if (!isHomeInFront()) return false
    add(EntryEditorRoute(creationTransitionId = sourceId, creationTransitionShape = sourceShape))
    return true
}

/** Whether Home is on screen, alone or with an item from its Library open beside the grid. */
private fun List<NavKey>.isHomeInFront(): Boolean {
    val top = lastOrNull()
    return top == HomeRoute || (top is MediaDetailRoute && top.fromLibrary && getOrNull(lastIndex - 1) == HomeRoute)
}

internal fun MutableList<NavKey>.homeEntryCreation(launcher: EntryCreationLauncher): () -> Unit =
    {
        tryLaunchHomeEditor(launcher.currentSourceId, launcher.currentSourceShape)
    }
