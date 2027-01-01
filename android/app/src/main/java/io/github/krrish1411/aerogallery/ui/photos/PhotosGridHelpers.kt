package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlin.math.max
import kotlin.math.min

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
                    if (zoomAccumulator > 1.28f && gridColumns > 2) {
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

/**
 * Google Photos-style drag-to-multi-select modifier.
 * Active only when already in selection mode so normal 1-finger scrolling is unaffected.
 */
internal fun Modifier.dragMultiSelect(
    gridState: LazyGridState,
    entries: List<TimelineEntry>,
    enabled: Boolean,
    onDragSelectRange: (Set<Long>) -> Unit,
    onHapticTick: () -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(gridState, entries) {
        fun hitTestIndex(pos: Offset): Int? {
            val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                pos.x >= info.offset.x &&
                    pos.x <= info.offset.x + info.size.width &&
                    pos.y >= info.offset.y &&
                    pos.y <= info.offset.y + info.size.height
            } ?: return null
            return item.index.takeIf { it in entries.indices }
        }

        var anchorIndex: Int? = null
        var lastHitIndex: Int? = null

        detectDragGestures(
            onDragStart = { start ->
                val hit = hitTestIndex(start)
                anchorIndex = hit
                lastHitIndex = hit
            },
            onDragEnd = {
                anchorIndex = null
                lastHitIndex = null
            },
            onDragCancel = {
                anchorIndex = null
                lastHitIndex = null
            },
            onDrag = { change, _ ->
                val startIdx = anchorIndex ?: return@detectDragGestures
                val currentIdx = hitTestIndex(change.position) ?: return@detectDragGestures
                if (currentIdx != lastHitIndex) {
                    lastHitIndex = currentIdx
                    val lo = min(startIdx, currentIdx)
                    val hi = max(startIdx, currentIdx)
                    val ids = HashSet<Long>()
                    for (i in lo..hi) {
                        val tile = entries.getOrNull(i) as? TimelineEntry.MediaTile ?: continue
                        ids.add(tile.item.id)
                    }
                    if (ids.isNotEmpty()) {
                        onHapticTick()
                        onDragSelectRange(ids)
                    }
                }
            },
        )
    }
}
