package app.logdate.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Compose on iOS has no drops from other apps, so nothing ever arrives here. */
@Composable
actual fun Modifier.dropTarget(
    accepts: (DragContents) -> Boolean,
    onActiveChanged: (Boolean) -> Unit,
    onDrop: (DroppedItems) -> Boolean,
): Modifier = this
