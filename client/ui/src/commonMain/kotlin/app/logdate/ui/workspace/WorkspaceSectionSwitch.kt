@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.platform.PlatformIcons
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.workspace_section_switch_label
import org.jetbrains.compose.resources.stringResource

/** A compact section selector for a panel header; the panel owns its framing. */
@Composable
fun WorkspaceSectionSwitch(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = labels.getOrNull(selectedIndex) ?: return
    val chooseSectionDescription = stringResource(Res.string.workspace_section_switch_label)
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier =
                Modifier.semantics {
                    contentDescription = chooseSectionDescription
                    stateDescription = selected
                },
        ) {
            // Large text beside a map or list needs the second line to show the whole name.
            Text(selected, Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(PlatformIcons.expandMore(), null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            labels.forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    onSelect(index)
                })
            }
        }
    }
}
