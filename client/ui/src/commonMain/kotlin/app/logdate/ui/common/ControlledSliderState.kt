package app.logdate.ui.common

import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * A [SliderState] for a slider whose caller owns the value, as Material 3's value-based `Slider`
 * overload kept it: the thumb follows [value] on every recomposition, the caller updates [value]
 * from `onValueChange`, and the state is recreated when [steps] or [valueRange] change.
 */
@Composable
fun rememberControlledSliderState(
    value: Float,
    steps: Int = 0,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
): SliderState {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value
    return state
}
