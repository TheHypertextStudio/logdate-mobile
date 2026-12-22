package app.logdate.navigation

import androidx.compose.runtime.Composable
import app.logdate.feature.journals.ui.creation.rememberMediaPickerLauncher
import app.logdate.feature.library.ui.add.LibraryAddViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * Opens the system's photo picker and adds what is chosen to the Library. The [LibraryAddViewModel]
 * is the one the Library on the same page reads, so it shows how far along adding is.
 */
@Composable
internal fun rememberLibraryPicker(): () -> Unit {
    val adding: LibraryAddViewModel = koinViewModel()
    val picker = rememberMediaPickerLauncher { adding.add(it) }
    return picker::launchPicker
}
