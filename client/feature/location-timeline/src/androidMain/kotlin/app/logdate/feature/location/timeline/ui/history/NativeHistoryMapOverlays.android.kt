@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import android.app.Activity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import app.logdate.client.text.asString
import app.logdate.shared.model.location.TravelMode
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Dot
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.PatternItem
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberUpdatedMarkerState

@Composable
internal fun RenderHistoryMarker(
    marker: HistoryMapMarker,
    selected: Boolean,
    darkTheme: Boolean,
    primaryArgb: Int,
    density: Float,
    densityBucket: Int,
    onSelect: () -> Unit,
) {
    val kind = if (marker.confirmedStay) MarkerVisualKind.Confirmed else MarkerVisualKind.Approximate
    val icon =
        remember(kind, marker.ordinal, marker.category, selected, marker.memoryCount, darkTheme, primaryArgb, densityBucket) {
            HistoryMarkerBitmapCache.descriptor(
                MarkerBitmapKey(
                    kind = kind,
                    ordinal = marker.ordinal ?: 0,
                    category = marker.category,
                    selected = selected,
                    memoryCount = marker.memoryCount,
                    clusterCount = 0,
                    darkTheme = darkTheme,
                    primaryArgb = primaryArgb,
                    densityBucket = densityBucket,
                ),
                density,
            )
        }
    val zIndex =
        when {
            selected -> 50f
            marker.memoryCount > 0 -> 15f
            marker.confirmedStay -> 10f
            else -> 5f
        }
    Marker(
        state = rememberUpdatedMarkerState(position = marker.coordinate.toLatLng()),
        title = marker.label.asString(),
        icon = icon,
        zIndex = zIndex,
        anchor = Offset(0.5f, 0.5f),
        onClick = {
            onSelect()
            true
        },
    )
}

internal fun patternForMode(
    mode: TravelMode,
    isConnector: Boolean,
): List<PatternItem>? =
    when {
        isConnector -> listOf(Dot(), Gap(16f))
        mode == TravelMode.WALKING -> listOf(Dot(), Gap(10f))
        mode == TravelMode.RUNNING -> listOf(Dash(18f), Gap(8f))
        mode == TravelMode.CYCLING -> listOf(Dash(26f), Gap(10f))
        mode == TravelMode.UNKNOWN -> listOf(Dash(14f), Gap(10f))
        else -> null
    }

internal suspend fun fitDayBounds(
    camera: CameraPositionState,
    coordinates: List<HistoryCoordinate>,
    animate: Boolean,
    reduceMotion: Boolean,
) {
    val points = coordinates.map { it.toLatLng() }.distinct()
    if (points.isEmpty()) return
    val update =
        if (points.size == 1) {
            CameraUpdateFactory.newLatLngZoom(points.first(), 15f)
        } else {
            CameraUpdateFactory.newLatLngBounds(
                LatLngBounds.builder().apply { points.forEach(::include) }.build(),
                48,
            )
        }
    if (animate && !reduceMotion) camera.animate(update, 350) else camera.move(update)
}

internal suspend fun fitClusterBounds(
    camera: CameraPositionState,
    coordinates: List<HistoryCoordinate>,
    reduceMotion: Boolean,
) {
    val points = coordinates.map { it.toLatLng() }.distinct()
    if (points.isEmpty()) return
    val update =
        if (points.size == 1) {
            CameraUpdateFactory.newLatLngZoom(points.first(), 15f)
        } else {
            CameraUpdateFactory.newLatLngBounds(
                LatLngBounds.builder().apply { points.forEach(::include) }.build(),
                64,
            )
        }
    if (reduceMotion) camera.move(update) else camera.animate(update, 350)
    if (camera.position.zoom > 15f) {
        camera.move(CameraUpdateFactory.zoomTo(15f))
    }
}

internal fun HistoryCoordinate.toLatLng() = LatLng(latitude, longitude)

/** Draws the status bar's icons light while satellite pictures are behind them, then puts them back. */
@Composable
internal fun LightStatusBarIcons(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        val window = (view.context as? Activity)?.window
        if (!active || window == null) return@DisposableEffect onDispose {}
        val controller = WindowInsetsControllerCompat(window, view)
        val darkIcons = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = darkIcons }
    }
}
