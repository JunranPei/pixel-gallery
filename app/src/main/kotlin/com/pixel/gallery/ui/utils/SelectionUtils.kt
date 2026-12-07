package com.pixel.gallery.ui.utils

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Long-press drag selection for a non-reversed photo grid. */
@Composable
fun Modifier.photoGridDragSelect(
    gridState: LazyGridState,
    items: List<Any>,
    selectedIds: Set<Long>,
    onSelectionChange: (PersistentSet<Long>) -> Unit,
    photoId: (Any) -> Long?,
    itemKey: (Int) -> Any,
    leftContentPaddingPx: Float = 0f,
): Modifier {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val viewConfiguration = LocalViewConfiguration.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentItems by rememberUpdatedState(items)
    val currentSelection by rememberUpdatedState(selectedIds)
    val currentSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentPhotoId by rememberUpdatedState(photoId)
    val currentItemKey by rememberUpdatedState(itemKey)
    val currentLeftPadding by rememberUpdatedState(leftContentPaddingPx)
    var drag by remember { mutableStateOf<PhotoDragRangeSelection?>(null) }
    var autoScrollSpeed by remember { mutableFloatStateOf(0f) }
    var lastPointerPosition by remember { mutableStateOf(Offset.Unspecified) }
    val autoScrolling by remember { derivedStateOf { autoScrollSpeed != 0f } }

    fun stopDrag() {
        drag = null
        autoScrollSpeed = 0f
        lastPointerPosition = Offset.Unspecified
    }

    fun updateAt(position: Offset) {
        val active = drag ?: return
        if (active.items !== currentItems) {
            stopDrag()
            return
        }
        val item = gridState.photoGridItemAt(position, currentLeftPadding) ?: return
        val id = active.items.getOrNull(item.index)?.let(currentPhotoId)
        if (id != null && item.key == currentItemKey(item.index)) {
            active.update(item.index)?.let(currentSelectionChange)
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) stopDrag()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(gridState, autoScrolling) {
        if (!autoScrolling) return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (isActive && autoScrollSpeed != 0f) {
            val frame = withFrameNanos { it }
            val speed = autoScrollSpeed
            val distance = photoDragScrollDistance(speed, frame - previousFrame)
            previousFrame = frame
            if (drag?.items !== currentItems || (speed < 0 && !gridState.canScrollBackward) ||
                (speed > 0 && !gridState.canScrollForward)) {
                if (drag?.items !== currentItems) stopDrag() else autoScrollSpeed = 0f
                break
            }
            if (distance != 0f) {
                gridState.scrollBy(distance)
                val position = lastPointerPosition
                if (position != Offset.Unspecified) updateAt(position)
            }
        }
    }

    return pointerInput(gridState, lifecycle, viewConfiguration) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val startItems = currentItems
            var dragStarted = false
            val longPress = scope.launch {
                delay(viewConfiguration.longPressTimeoutMillis)
                if (startItems !== currentItems || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                val item = gridState.photoGridItemAt(down.position, currentLeftPadding) ?: return@launch
                val id = startItems.getOrNull(item.index)?.let(currentPhotoId) ?: return@launch
                if (item.key != currentItemKey(item.index)) return@launch
                val session = PhotoDragRangeSelection(startItems, item.index, currentSelection, id, currentPhotoId)
                dragStarted = true
                drag = session
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                session.update(item.index)?.let(currentSelectionChange)
            }
            try {
                do {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.any { it.pressed && it.id != down.id }) {
                        longPress.cancel()
                        stopDrag()
                        break
                    }
                    if (dragStarted) {
                        change.consume()
                        if (drag == null) break
                        updateAt(change.position)
                        if (!change.pressed || drag == null) break
                        lastPointerPosition = change.position
                        val threshold = 100f
                        autoScrollSpeed = when {
                            change.position.y < threshold && gridState.canScrollBackward ->
                                (change.position.y - threshold) * 30f
                            change.position.y > size.height - threshold && gridState.canScrollForward ->
                                (change.position.y - (size.height - threshold)) * 30f
                            else -> 0f
                        }
                    } else {
                        val displacement = change.position - down.position
                        if (displacement.getDistance() > viewConfiguration.touchSlop) longPress.cancel()
                    }
                } while (change.pressed)
            } finally {
                longPress.cancel()
                stopDrag()
            }
        }
    }
}

internal fun photoDragScrollDistance(pixelsPerSecond: Float, elapsedNanos: Long): Float =
    pixelsPerSecond * (elapsedNanos.coerceIn(0L, 32_000_000L) / 1_000_000_000f)

internal class PhotoDragRangeSelection(
    val items: List<Any>,
    private val anchor: Int,
    initialSelection: Set<Long>,
    anchorId: Long,
    private val photoId: (Any) -> Long?,
) {
    private val initialSelection = initialSelection.toPersistentSet()
    private val selecting = anchorId !in initialSelection
    private var selection = this.initialSelection
    private var previousRange = IntRange.EMPTY

    fun update(index: Int): PersistentSet<Long>? {
        if (anchor !in items.indices || index !in items.indices) return null
        val range = minOf(anchor, index)..maxOf(anchor, index)
        if (range == previousRange) return null
        val next = selection.builder()
        var changed = false

        fun apply(start: Int, end: Int, entering: Boolean) {
            for (position in start..end) {
                val id = photoId(items[position]) ?: continue
                val selected = if (entering) selecting else id in initialSelection
                val updated = if (selected) next.add(id) else next.remove(id)
                changed = changed || updated
            }
        }

        if (previousRange.isEmpty()) {
            apply(range.first, range.last, entering = true)
        } else {
            // Both ranges contain the anchor. Only their ends can change.
            apply(previousRange.first, range.first - 1, entering = false)
            apply(range.last + 1, previousRange.last, entering = false)
            apply(range.first, previousRange.first - 1, entering = true)
            apply(previousRange.last + 1, range.last, entering = true)
        }
        previousRange = range
        if (!changed) return null
        selection = next.build()
        return selection
    }
}

/**
 * A modifier that detects pinch-to-zoom gestures to dynamically change the number of columns in a grid.
 */
fun Modifier.pinchToZoomColumns(
    currentColumns: Int,
    onColumnsChange: (Int) -> Unit,
    minColumns: Int = 2,
    maxColumns: Int = 6,
    isEnabled: () -> Boolean = { true },
): Modifier = composed {
    val columnsNow by rememberUpdatedState(currentColumns)
    val onChangeNow by rememberUpdatedState(onColumnsChange)
    val enabledNow by rememberUpdatedState(isEnabled)

    // Keep the same recognizer alive as the grid reflows. Restarting pointerInput on
    // each column change loses the active two-finger gesture partway through a pinch.
    this.pointerInput(minColumns, maxColumns) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var requestedColumns = columnsNow.coerceIn(minColumns, maxColumns)
            var accumulated = 1f
            var multiTouch = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.filter { it.pressed }
                if (!enabledNow()) {
                    accumulated = 1f
                    continue
                }
                if (fingers.size >= 2) {
                    multiTouch = true
                    event.changes.forEach { it.consume() }
                    val first = fingers[0]
                    val second = fingers[1]
                    if (first.previousPressed && second.previousPressed) {
                        val previous = (first.previousPosition - second.previousPosition).getDistance()
                        val distance = (first.position - second.position).getDistance()
                        if (previous > 0f && distance > 0f) {
                            accumulated *= distance / previous
                            while (accumulated >= 1.25f && requestedColumns > minColumns) {
                                requestedColumns--
                                accumulated /= 1.25f
                                onChangeNow(requestedColumns)
                            }
                            while (accumulated <= 0.8f && requestedColumns < maxColumns) {
                                requestedColumns++
                                accumulated /= 0.8f
                                onChangeNow(requestedColumns)
                            }
                            if ((requestedColumns == minColumns && accumulated > 1f) ||
                                (requestedColumns == maxColumns && accumulated < 1f)) accumulated = 1f
                        }
                    }
                } else {
                    accumulated = 1f
                    // Releasing the second finger must never click the album underneath.
                    if (multiTouch) event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
