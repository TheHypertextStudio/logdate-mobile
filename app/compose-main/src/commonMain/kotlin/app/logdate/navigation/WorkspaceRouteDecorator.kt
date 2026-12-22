@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavEntryDecorator
import app.logdate.ui.adaptive.ActivityRouteFrame
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.activityPresentation

/** Frames registered reading content without enrolling its activity in Home. */
@Composable
fun <T : Any> rememberWorkspaceRouteDecorator(): NavEntryDecorator<T> =
    remember {
        NavEntryDecorator { entry ->
            val framed =
                when (val presentation = entry.activityPresentation()) {
                    is ActivityPresentation.Collection -> true
                    is ActivityPresentation.Detail -> !presentation.fillsScreen
                    else -> false
                }
            @StaticBranch(StaticBranchReason.Navigation)
            if (framed) ActivityRouteFrame { entry.Content() } else entry.Content()
        }
    }
