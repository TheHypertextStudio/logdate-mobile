@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_media_loading
import logdate.client.feature.rewind.generated.resources.rewind_media_ready
import logdate.client.feature.rewind.generated.resources.rewind_media_unavailable
import org.jetbrains.compose.resources.stringResource

sealed interface RewindMemoryLoadState {
    data object Loading : RewindMemoryLoadState

    data object Ready : RewindMemoryLoadState

    data object Unavailable : RewindMemoryLoadState
}

/** The actual memory container stays mounted while only its status content changes. */
@Composable
fun RewindMemoryFrame(
    memoryId: String,
    loadState: RewindMemoryLoadState,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    backgroundColor: Color = Color(0xFF1A1A1A),
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val description =
        when (loadState) {
            RewindMemoryLoadState.Loading -> stringResource(Res.string.rewind_media_loading)
            RewindMemoryLoadState.Ready -> stringResource(Res.string.rewind_media_ready)
            RewindMemoryLoadState.Unavailable -> errorMessage ?: stringResource(Res.string.rewind_media_unavailable)
        }
    // The memory fades in as its status leaves, so the two never swap on one frame.
    val contentAlpha by animateFloatAsState(
        targetValue = if (loadState == RewindMemoryLoadState.Ready) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "memoryContentAlpha",
    )
    key(memoryId) {
        Box(
            modifier.clip(shape).background(backgroundColor).testTag("rewind_memory_$memoryId").semantics {
                stateDescription =
                    description
            },
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .alpha(contentAlpha)
                    .semantics { if (loadState != RewindMemoryLoadState.Ready) hideFromAccessibility() },
                contentAlignment = Alignment.TopStart,
                propagateMinConstraints = true,
                content = content,
            )
            val statusInput =
                if (loadState == RewindMemoryLoadState.Ready) {
                    Modifier
                } else {
                    // Win child hit testing without consuming the story's gestures.
                    Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                }
            Box(Modifier.matchParentSize().then(statusInput), contentAlignment = Alignment.Center) {
                ContentSwap(targetState = loadState, contentAlignment = Alignment.Center) { shown ->
                    when (shown) {
                        RewindMemoryLoadState.Loading -> {
                            LoadingIndicator(Modifier.loadingDescription(), color = Color.White)
                        }

                        RewindMemoryLoadState.Ready -> {}

                        RewindMemoryLoadState.Unavailable -> {
                            Text(
                                errorMessage ?: stringResource(Res.string.rewind_media_unavailable),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                                modifier =
                                    Modifier
                                        .padding(
                                            24.dp,
                                        ).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                                        .padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
