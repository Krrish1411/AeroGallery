package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Google Photos-style daily timeline header row with inline Select/Deselect toggle.
 */
@Composable
internal fun PhotosDayHeaderRow(
    entry: TimelineEntry.DayHeader,
    inSelection: Boolean,
    allDaySelected: Boolean,
    onToggleSelectDay: () -> Unit,
) {
    val colors = Aero.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium.tnum(),
                color = colors.textPrimary,
            )
            if (entry.subtitle.isNotEmpty()) {
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall.tnum(),
                    color = colors.textSecondary,
                )
            }
        }
        if (inSelection) {
            Text(
                text = if (allDaySelected) "Deselect" else "Select",
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                    .clickable(onClick = onToggleSelectDay)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Clean 2-finger-only pinch-zoom modifier for toggling grid density (3 ↔ 4 ↔ 5 cols).
 * Never consumes 1-finger touch events so normal scrolling stays zero-overhead.
 */
internal fun Modifier.gridPinchZoom(
    gridColumns: Int,
    onStepColumns: (Int) -> Unit,
): Modifier = pointerInput(gridColumns) {
    var zoomAccumulator = 1f
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } >= 2) {
                val zoom = event.calculateZoom()
                if (zoom != 1f) {
                    zoomAccumulator *= zoom
                    if (zoomAccumulator > 1.28f && gridColumns > 3) {
                        onStepColumns(gridColumns - 1)
                        zoomAccumulator = 1f
                    } else if (zoomAccumulator < 0.78f && gridColumns < 5) {
                        onStepColumns(gridColumns + 1)
                        zoomAccumulator = 1f
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (event.changes.any { it.pressed })
        zoomAccumulator = 1f
    }
}
