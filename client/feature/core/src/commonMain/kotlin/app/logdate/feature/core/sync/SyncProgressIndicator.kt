@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.sync

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.ui.motion.ContentSwap

/**
 * Material 3 Expressive loading indicator for a sync/backup run: determinate when [total] is a
 * real, positive count, indeterminate otherwise (unknown total, or a total that hasn't arrived
 * yet).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SyncProgressIndicator(
    total: Int?,
    completed: Int,
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = total?.takeIf { it > 0 },
        contentAlignment = Alignment.Center,
        contentKey = { it != null },
        label = "SyncProgressIndicator",
    ) { shownTotal ->
        if (shownTotal != null) {
            LoadingIndicator(
                progress = { completed.toFloat() / shownTotal.toFloat() },
                modifier = modifier,
            )
        } else {
            LoadingIndicator(modifier = modifier)
        }
    }
}
