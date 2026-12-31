package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.components.rememberFullResPhotoRequest
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.75f
private const val ZOOM_ACTIVE_THRESHOLD = 1.02f
private const val ZOOM_ANIM_MS = 220

/**
 * Reusable 60/120Hz pinch-to-zoom, double-tap zoom, pan-with-bounds-clamping,
 * and swipe-down-to-dismiss composable for [MediaViewerScreen] pager pages.
 */
@Composable
fun ZoomablePhotoPage(
    media: MediaItem,
    isCurrentPage: Boolean,
    onScaleChanged: (Float) -> Unit,
    onTap: () -> Unit,
    onDismissDragY: (Float) -> Unit,
    onDismiss: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 140.dp.toPx() } }
    val infoThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }

    val scaleAnim = remember { Animatable(MIN_SCALE) }
    val offsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(raw: Offset, targetScale: Float): Offset {
        if (targetScale <= MIN_SCALE || containerSize.width == 0 || containerSize.height == 0) {
            return Offset.Zero
        }
        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        val imgAspect = if (media.width > 0 && media.height > 0) {
            media.width.toFloat() / media.height.toFloat()
        } else {
            cw / ch
        }
        val containerAspect = cw / ch
        val displayW: Float
        val displayH: Float
        if (imgAspect > containerAspect) {
            displayW = cw
            displayH = cw / imgAspect
        } else {
            displayH = ch
            displayW = ch * imgAspect
        }
        val maxX = ((displayW * targetScale - cw) / 2f).coerceAtLeast(0f)
        val maxY = ((displayH * targetScale - ch) / 2f).coerceAtLeast(0f)
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY),
        )
    }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && (scaleAnim.value != MIN_SCALE || offsetAnim.value != Offset.Zero)) {
            scaleAnim.snapTo(MIN_SCALE)
            offsetAnim.snapTo(Offset.Zero)
            onDismissDragY(0f)
        }
        if (isCurrentPage) {
            onScaleChanged(scaleAnim.value)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(media.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tapPos ->
                        val animSpec = tween<Float>(durationMillis = ZOOM_ANIM_MS, easing = FastOutSlowInEasing)
                        val offsetSpec = tween<Offset>(durationMillis = ZOOM_ANIM_MS, easing = FastOutSlowInEasing)
                        if (scaleAnim.value > ZOOM_ACTIVE_THRESHOLD) {
                            onScaleChanged(MIN_SCALE)
                            scope.launch { scaleAnim.animateTo(MIN_SCALE, animSpec) }
                            scope.launch { offsetAnim.animateTo(Offset.Zero, offsetSpec) }
                        } else {
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val targetScale = DOUBLE_TAP_SCALE
                            val targetOffset = clampOffset((center - tapPos) * (targetScale - 1f), targetScale)
                            onScaleChanged(targetScale)
                            scope.launch { scaleAnim.animateTo(targetScale, animSpec) }
                            scope.launch { offsetAnim.animateTo(targetOffset, offsetSpec) }
                        }
                    },
                )
            }
            .pointerInput(media.id, containerSize) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDragAccum = 0f
                    var isVerticalDismissDrag = false
                    var dragDecided = false

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }

                        if (pressedCount >= 2) {
                            isVerticalDismissDrag = false
                            dragDecided = true
                            onDismissDragY(0f)
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val oldScale = scaleAnim.value
                                val newScale = (oldScale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                                val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                val focusDelta = (centroid - center) * (1f - newScale / oldScale)
                                val nextOffset = clampOffset(offsetAnim.value + panChange + focusDelta, newScale)
                                scope.launch {
                                    scaleAnim.snapTo(newScale)
                                    offsetAnim.snapTo(nextOffset)
                                }
                                onScaleChanged(newScale)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else if (pressedCount == 1) {
                            val panChange = event.calculatePan()
                            if (scaleAnim.value > ZOOM_ACTIVE_THRESHOLD) {
                                val nextOffset = clampOffset(offsetAnim.value + panChange, scaleAnim.value)
                                scope.launch { offsetAnim.snapTo(nextOffset) }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (panChange != Offset.Zero) {
                                if (!dragDecided) {
                                    if (abs(panChange.y) > abs(panChange.x) * 1.35f) {
                                        isVerticalDismissDrag = true
                                        dragDecided = true
                                    } else if (abs(panChange.x) > 8f) {
                                        dragDecided = true
                                    }
                                }
                                if (isVerticalDismissDrag) {
                                    verticalDragAccum = (verticalDragAccum + panChange.y).coerceIn(-260f, 520f)
                                    onDismissDragY(verticalDragAccum)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (isVerticalDismissDrag) {
                        when {
                            verticalDragAccum > dismissThresholdPx -> onDismiss()
                            verticalDragAccum < -infoThresholdPx -> onOpenInfo()
                        }
                        onDismissDragY(0f)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val fullRequest = rememberFullResPhotoRequest(media)
        AsyncImage(
            model = fullRequest,
            contentDescription = media.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                    translationX = offsetAnim.value.x
                    translationY = offsetAnim.value.y
                },
        )
    }
}
