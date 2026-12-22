package app.logdate.feature.editor.ui.image

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.more_options
import org.jetbrains.compose.resources.stringResource

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MediaActionsMenu(
    presentation: PhotoPresentation,
    onPresentationChange: (PhotoPresentation) -> Unit,
    isVideo: Boolean,
    altText: String,
    onAltTextChange: (String) -> Unit,
    deleteLabel: String,
    onDeleteRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var describing by rememberSaveable { mutableStateOf(false) }
    Box(modifier.padding(8.dp)) {
        FilledIconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("photo_actions"),
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.mediaScrim,
                    contentColor = MaterialTheme.colorScheme.onMediaScrim,
                ),
        ) {
            Icon(PlatformIcons.more(), stringResource(Res.string.more_options))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            MediaMenuItems(
                presentation = presentation,
                onPresentationChange = {
                    onPresentationChange(it)
                    expanded = false
                },
                isVideo = isVideo,
                altText = altText,
                onDescribe = {
                    expanded = false
                    describing = true
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(deleteLabel) },
                leadingIcon = { Icon(PlatformIcons.delete(), contentDescription = null) },
                onClick = {
                    expanded = false
                    onDeleteRequested()
                },
            )
        }
    }
    if (describing) {
        MediaDescriptionDialog(
            isVideo = isVideo,
            altText = altText,
            onSave = {
                onAltTextChange(it)
                describing = false
            },
            onDismiss = { describing = false },
        )
    }
}
