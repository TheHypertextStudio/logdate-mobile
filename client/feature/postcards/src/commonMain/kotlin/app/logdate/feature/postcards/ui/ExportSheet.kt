@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformSheet
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_export_and_share
import logdate.client.feature.postcards.generated.resources.postcards_export_print
import logdate.client.feature.postcards.generated.resources.postcards_export_ready
import logdate.client.feature.postcards.generated.resources.postcards_export_rendering
import logdate.client.feature.postcards.generated.resources.postcards_export_save_to_files
import logdate.client.feature.postcards.generated.resources.postcards_export_title
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_share
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Export UI that adapts by screen size:
 * - **Compact (phones):** ModalBottomSheet
 * - **Expanded (tablets, desktop):** AlertDialog
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    document: PostcardDocument,
    viewModel: ExportViewModel,
    stickerUriMap: Map<Uuid, String> = emptyMap(),
    onShareResult: (uri: String) -> Unit,
    onSaveToFiles: ((uri: String) -> Unit)? = null,
    onPrint: ((uri: String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val isExpanded =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND)

    val onDismissRequest = {
        viewModel.dismiss()
        onDismiss()
    }

    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (isExpanded) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = { Text(stringResource(Res.string.postcards_export_title), modifier = Modifier.headingText()) },
            text = {
                ExportContent(
                    viewModel = viewModel,
                    document = document,
                    stickerUriMap = stickerUriMap,
                    onShareResult = onShareResult,
                    onSaveToFiles = onSaveToFiles,
                    onPrint = onPrint,
                )
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(UiRes.string.common_cancel))
                }
            },
        )
    } else {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        PlatformSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(Res.string.postcards_export_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.headingText(),
                )
                Spacer(Modifier.height(16.dp))
                ExportContent(
                    viewModel = viewModel,
                    document = document,
                    stickerUriMap = stickerUriMap,
                    onShareResult = onShareResult,
                    onSaveToFiles = onSaveToFiles,
                    onPrint = onPrint,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ExportContent(
    viewModel: ExportViewModel,
    document: PostcardDocument,
    stickerUriMap: Map<Uuid, String>,
    onShareResult: (uri: String) -> Unit,
    onSaveToFiles: ((uri: String) -> Unit)? = null,
    onPrint: ((uri: String) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsState()

    ContentSwap(
        targetState = state,
        contentAlignment = Alignment.TopCenter,
        contentKey = { if (it is ExportUiState.Idle) ExportUiState.Ready::class else it::class },
    ) { current ->
        when (current) {
            is ExportUiState.Idle,
            is ExportUiState.Ready,
            -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val selectedPreset =
                        (current as? ExportUiState.Ready)?.preset
                            ?: ExportPreset.STORY

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = preset == selectedPreset,
                                onClick = { viewModel.selectPreset(preset) },
                                label = { Text(preset.label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    Button(
                        onClick = { viewModel.render(document, stickerUriMap) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(Res.string.postcards_export_and_share))
                    }
                }
            }

            is ExportUiState.Rendering -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingIndicator()
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(Res.string.postcards_export_rendering), style = MaterialTheme.typography.bodyMedium)
                }
            }

            is ExportUiState.Complete -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(Res.string.postcards_export_ready), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { onShareResult(current.result.uri) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(UiRes.string.common_share))
                    }
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (onSaveToFiles != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onSaveToFiles(current.result.uri) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(Res.string.postcards_export_save_to_files))
                        }
                    }
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (onPrint != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onPrint(current.result.uri) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(Res.string.postcards_export_print))
                        }
                    }
                }
            }

            is ExportUiState.Failed -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        current.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.startExport() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(UiRes.string.common_try_again))
                    }
                }
            }
        }
    }
}
