package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.logdate.feature.postcards.model.InkPoint

/**
 * State for an in-progress ink stroke being drawn by the user, used by the handwriting page.
 */
class InkCaptureState {
    var points by mutableStateOf<List<InkPoint>>(emptyList())
        internal set
    var isDrawing by mutableStateOf(false)
        internal set

    fun beginStroke(
        x: Float,
        y: Float,
        pressure: Float = 1f,
    ) {
        points = listOf(InkPoint(x, y, pressure))
        isDrawing = true
    }

    fun addPoint(
        x: Float,
        y: Float,
        pressure: Float = 1f,
    ) {
        if (isDrawing) {
            points = points + InkPoint(x, y, pressure)
        }
    }

    fun endStroke(): List<InkPoint> {
        isDrawing = false
        val result = points.toList()
        points = emptyList()
        return result
    }
}

@Composable
fun rememberInkCaptureState(): InkCaptureState = remember { InkCaptureState() }
