@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.rewind.ui.RewindPanelUiState
import app.logdate.shared.model.RewindSurfaceTone
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.common.touchShortcut
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.workspace.LocalWorkspacePlaybackInsets
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_chapter_fallback_title
import logdate.client.feature.rewind.generated.resources.rewind_chapters
import logdate.client.feature.rewind.generated.resources.rewind_chapters_close
import org.jetbrains.compose.resources.stringResource

/**
 * Zoomed-out chapter navigation grid letting the reader jump directly to any panel in the story.
 */
@Composable
internal fun RewindChaptersOverlay(
    panels: List<RewindPanelUiState>,
    currentIndex: Int,
    onSelectPanel: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sharedScope = LocalRewindSharedTransitionScope.current
    val visibilityScope = LocalRewindAnimatedVisibilityScope.current
    val reduceMotion by rememberSystemReduceMotion()

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color(0xEC180D14))
                .touchShortcut(onTap = onDismiss)
                .windowInsetsPadding(
                    LocalWorkspacePlaybackInsets.current.only(
                        WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal,
                    ),
                ).padding(horizontal = 20.dp, vertical = 28.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(Res.string.rewind_chapters),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color(0xFFFFF3E6),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.headingText(),
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.rewind_chapters_close), color = Color(0xFFFFF3E6))
                }
            }
            Spacer(Modifier.height(16.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(panels) { index, panel ->
                    val isCurrent = index == currentIndex
                    val isPaper = panel.surfaceTone == RewindSurfaceTone.PAPER
                    val tileBg = if (isPaper) Color(0xFFFFF3E6) else Color(0xFF2B1A24)
                    val titleColor = if (isPaper) Color(0xFF49303F) else Color(0xFFFFF3E6)
                    val indexColor = if (isPaper) Color(0xFFA85F4E) else Color(0xFFF1C4A3)
                    val tileShape = RoundedCornerShape(12.dp)
                    val sharedTileModifier =
                        if (!reduceMotion && sharedScope != null && visibilityScope != null) {
                            with(sharedScope) {
                                Modifier.sharedBounds(
                                    sharedContentState = rememberSharedContentState(key = rewindPanelSharedKey(index)),
                                    animatedVisibilityScope = visibilityScope,
                                )
                            }
                        } else {
                            Modifier
                        }
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier =
                            Modifier
                                .aspectRatio(0.85f)
                                .then(sharedTileModifier)
                                .clip(tileShape)
                                .background(tileBg)
                                .then(
                                    if (isCurrent) {
                                        Modifier.border(2.dp, Color(0xFFF1C4A3), tileShape)
                                    } else {
                                        Modifier
                                    },
                                ).clickableButton { onSelectPanel(index) }
                                .padding(14.dp),
                    ) {
                        Text(
                            text = (index + 1).toString().padStart(2, '0'),
                            style = MaterialTheme.typography.labelLarge,
                            color = indexColor,
                        )
                        Text(
                            text = panel.chapterTitle.ifBlank { stringResource(Res.string.rewind_chapter_fallback_title, index + 1) },
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 23.sp),
                            color = titleColor,
                            fontWeight = FontWeight.Medium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
