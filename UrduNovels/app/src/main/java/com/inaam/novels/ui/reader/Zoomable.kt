package com.inaam.novels.ui.reader

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    internal var size = IntSize.Zero

    val isZoomed get() = scale > 1.01f

    internal fun transform(zoomChange: Float, pan: Offset, centroid: Offset) {
        val newScale = (scale * zoomChange).coerceIn(MIN, MAX)
        val center = Offset(size.width / 2f, size.height / 2f)
        val k = newScale / scale
        val rel = centroid - center
        val newOffset = rel - (rel - offset) * k + pan
        scale = newScale
        offset = clamp(newOffset, newScale)
    }

    internal fun panBy(delta: Offset) {
        offset = clamp(offset + delta, scale)
    }

    internal fun set(newScale: Float, newOffset: Offset) {
        scale = newScale
        offset = clamp(newOffset, newScale)
    }

    fun reset() = set(1f, Offset.Zero)

    private fun clamp(o: Offset, s: Float): Offset {
        val maxX = (s - 1f) * size.width / 2f
        val maxY = (s - 1f) * size.height / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    companion object {
        const val MIN = 1f
        const val MAX = 5f
        const val DOUBLE_TAP = 2.5f
    }
}

/**
 * Two-finger pinch zoom + pan around a scrolling list.
 * One finger still scrolls the pages normally; double-tap zooms in/out.
 */
@Composable
fun ZoomableBox(
    state: ZoomState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { state.size = it }
            .pointerInput(state) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            state.transform(
                                event.calculateZoom(),
                                event.calculatePan(),
                                event.calculateCentroid(useCurrent = true),
                            )
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (state.isZoomed) {
                            // Sideways pan while zoomed; vertical movement scrolls the pages.
                            val pan = event.calculatePan()
                            state.panBy(Offset(pan.x, 0f))
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(state) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        val fromScale = state.scale
                        val fromOffset = state.offset
                        val toScale = if (state.isZoomed) 1f else ZoomState.DOUBLE_TAP
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val toOffset = if (toScale == 1f) Offset.Zero else (center - tap) * (toScale - 1f)
                        scope.launch {
                            animate(0f, 1f) { t, _ ->
                                state.set(
                                    fromScale + (toScale - fromScale) * t,
                                    fromOffset + (toOffset - fromOffset) * t,
                                )
                            }
                        }
                    },
                )
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = state.scale
                    scaleY = state.scale
                    translationX = state.offset.x
                    translationY = state.offset.y
                },
        ) { content() }
    }
}

@Composable
fun rememberZoomState() = remember { ZoomState() }
