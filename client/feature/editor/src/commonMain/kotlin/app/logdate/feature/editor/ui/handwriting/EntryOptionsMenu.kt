@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.entry_page_drafts_count
import logdate.client.feature.editor.generated.resources.entry_page_float
import logdate.client.feature.editor.generated.resources.entry_page_options
import org.jetbrains.compose.resources.stringResource

/**
 * The entry's options: its saved drafts, and floating the entry where the platform allows it.
 *
 * The entry page always shows it. An open piece of writing, recording or camera shows it only while the
 * entry is untouched, because Back then leaves the entry and the entry page never appears.
 */
@Composable
internal fun EntryOptionsMenu(
    draftCount: Int,
    onShowDrafts: () -> Unit,
    onFloat: (() -> Unit)?,
    modifier: Modifier = Modifier,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalIconButton(onClick = { open = true }, colors = colors, modifier = Modifier.size(HeaderButtonSize)) {
            Icon(Icons.Outlined.MoreVert, stringResource(Res.string.entry_page_options))
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.entry_page_drafts_count, draftCount)) },
                enabled = draftCount > 0,
                modifier = Modifier.testTag("entry_open_drafts"),
                onClick = {
                    open = false
                    onShowDrafts()
                },
            )
            @StaticBranch(StaticBranchReason.OptionalSlot)
            if (onFloat != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.entry_page_float)) },
                    leadingIcon = { Icon(Icons.Outlined.PictureInPictureAlt, null) },
                    modifier = Modifier.testTag("entry_float"),
                    onClick = {
                        open = false
                        onFloat()
                    },
                )
            }
        }
    }
}
