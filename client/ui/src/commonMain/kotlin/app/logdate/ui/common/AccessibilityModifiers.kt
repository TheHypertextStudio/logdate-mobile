package app.logdate.ui.common

import androidx.compose.foundation.Indication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_loading
import org.jetbrains.compose.resources.stringResource

/**
 * Marks a title so that people using a screen reader can jump straight to it.
 *
 * Put it on the text of a screen title, a dialog title or a section title. Entry text and labels
 * inside rows are not headings.
 */
fun Modifier.headingText(): Modifier = semantics { heading() }

/**
 * Says "Loading" for a spinner that has no words next to it. A spinner beside text such as "Loading
 * drafts" doesn't need this, because the text is already read.
 */
@Composable
fun Modifier.loadingDescription(): Modifier {
    val description = stringResource(Res.string.common_loading)
    return semantics { contentDescription = description }
}

/**
 * Tells a screen reader that this surface is a button.
 *
 * Material's `Surface(onClick = …)` and `Card(onClick = …)` respond to taps but don't say what they
 * are, so pass this as their modifier. Everything else should use [clickableButton].
 */
fun Modifier.buttonRole(): Modifier = semantics { role = Role.Button }

/**
 * Makes a row, card or picture work as a button for touch, keyboards, switches and screen readers.
 *
 * Use this instead of `Modifier.clickable`, which screen readers don't announce as a button. For one
 * choice out of several, use `Modifier.selectable`. For on and off, use `Modifier.toggleable`.
 *
 * @param onClickLabel What a tap does, such as "Open day". A screen reader says "Double-tap to open day".
 */
fun Modifier.clickableButton(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier = clickable(enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)

/** [clickableButton] for a control that draws its own press effect. */
fun Modifier.clickableButton(
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier =
    clickable(
        interactionSource = interactionSource,
        indication = indication,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = Role.Button,
        onClick = onClick,
    )

/**
 * [clickableButton] with a second action on long press.
 *
 * @param onLongClickLabel What a long press does. Screen readers offer it by this name, so leave it null only
 *   while a long press changes nothing, such as holding an item that is already picked.
 * @param onLongClick The second action, or null when this item has none right now.
 */
fun Modifier.clickableButton(
    onLongClickLabel: String?,
    onLongClick: (() -> Unit)?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier =
    combinedClickable(
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = Role.Button,
        onLongClickLabel = onLongClickLabel.takeIf { onLongClick != null },
        onLongClick = onLongClick,
        onClick = onClick,
    )

/**
 * Names a slider and says its value in real units, such as "Boundary radius, 120 meters".
 *
 * Without it a screen reader only says a percentage. Use `PlaybackSlider` for a
 * position in a recording.
 */
fun Modifier.sliderValue(
    name: String,
    value: String,
): Modifier =
    semantics {
        contentDescription = name
        stateDescription = value
    }

/**
 * Responds to touch without adding anything for a screen reader to stop on.
 *
 * Use it only for a shortcut that repeats a named control, such as tapping the background to close a
 * picture that also has a close button.
 */
fun Modifier.touchShortcut(
    key: Any? = Unit,
    onTap: () -> Unit,
): Modifier = pointerInput(key) { detectTapGestures { onTap() } }
