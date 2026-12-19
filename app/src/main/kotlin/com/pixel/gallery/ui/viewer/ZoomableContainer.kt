package com.pixel.gallery.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlin.math.abs

internal fun shouldDoubleTapReturnToFit(
    zoomedIntent: Boolean,
    currentRenderedScale: Float,
): Boolean = zoomedIntent || abs(currentRenderedScale - 1f) > 0.01f

internal fun previewScaleAfterResize(userScale: Float, oldOriginalScale: Float, newOriginalScale: Float): Float =
    if (userScale <= 1.02f || oldOriginalScale <= 0f || newOriginalScale <= 0f) userScale
    else userScale * newOriginalScale / oldOriginalScale

/**
 * Custom zoom/pan container for the image viewer.
 *
 * Responsibilities:
 *  - Pinch-to-zoom with focal-point tracking
 *  - Single-finger pan (only when zoomed in, i.e. scale > 1.0)
 *  - Double-tap toggle between fit-screen (scale=1.0) and original-pixel (scale=scaleToOriginal)
 *  - Boundary clamping so image edges never leave the viewport
 *  - Event passthrough to HorizontalPager when not zoomed in
 *
 * This component does NOT touch SubSamplingImage or tile loading in any way.
 * It only reports (scale, offsetX, offsetY) via [onTransformChanged].
 */
@Composable
internal fun ZoomableContainer(
    modifier: Modifier = Modifier,
    coordinateGeometry: RotationLayerGeometry? = null,
    diagnosticsKey: String = "",
    minScale: Float = 0.333f,
    maxScale: Float = 3.0f,
    scaleToOriginal: Float = 1.0f,
    initialScale: Float = 1.0f,
    initialOffsetX: Float = 0.0f,
    initialOffsetY: Float = 0.0f,
    transformSyncRevision: Int = 0,
    enabled: Boolean = true,
    autoApplyTransformations: Boolean = true,
    // The fraction of container size the image occupies at userScale=1.0 (fit-to-screen).
    // e.g. for a landscape photo on a portrait screen: imageFitScaleX=1.0, imageFitScaleY=0.5
    // Pass 1.0f (default) to fall back to container-size clamping.
    imageFitScaleX: Float = 1.0f,
    imageFitScaleY: Float = 1.0f,
    onTap: () -> Unit = {},
    onZoomGestureStarted: () -> Unit = {},
    onZoomGestureEnded: () -> Unit = {},
    onPointerStrokeActiveChanged: (Boolean) -> Unit = {},
    onExternalTransformSynced: () -> Unit = {},
    onTransformFrame: (scale: Float, offsetX: Float, offsetY: Float) -> Unit = { _, _, _ -> },
    onTransformChanged: (scale: Float, offsetX: Float, offsetY: Float, fromUser: Boolean) -> Unit = { _, _, _, _ -> },
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    var actualSize by remember(diagnosticsKey) { mutableStateOf(IntSize.Zero) }
    val containerSize = coordinateGeometry?.let { IntSize(it.childWidth.toInt(), it.childHeight.toInt()) } ?: actualSize

    // Ensure minScale <= maxScale to prevent coerceIn crashes
    val safeMinScale = minOf(minScale, maxScale)
    val safeMaxScale = maxOf(minScale, maxScale)

    // A single normalized animation keeps scale and both offsets on the same frame.
    // Independent Animatables can settle on different frames, which is visible as a
    // short pause or correction immediately before the preview-to-tile handoff.
    val startingScale = initialScale.coerceIn(safeMinScale, safeMaxScale)
    val animProgress = remember(diagnosticsKey) { Animatable(1f) }
    var animationJob by remember(diagnosticsKey) { mutableStateOf<Job?>(null) }
    var renderScale by remember(diagnosticsKey) { mutableFloatStateOf(startingScale) }
    var renderOffsetX by remember(diagnosticsKey) { mutableFloatStateOf(initialOffsetX) }
    var renderOffsetY by remember(diagnosticsKey) { mutableFloatStateOf(initialOffsetY) }

    // Immediate tracking values used during gesture processing
    var gestureScale by remember(diagnosticsKey) { mutableFloatStateOf(startingScale) }
    var gestureOffsetX by remember(diagnosticsKey) { mutableFloatStateOf(initialOffsetX) }
    var gestureOffsetY by remember(diagnosticsKey) { mutableFloatStateOf(initialOffsetY) }
    var doubleTapZoomedIntent by remember(diagnosticsKey) {
        mutableStateOf(startingScale > 1.01f)
    }
    var animationGeneration by remember(diagnosticsKey) { mutableIntStateOf(0) }
    var zoomLifecycleOpen by remember(diagnosticsKey) { mutableStateOf(false) }
    ViewerDismissImageEligibility(bounds = {
        val width = containerSize.width.toFloat()
        val height = containerSize.height.toFloat()
        val halfWidth = width * imageFitScaleX * renderScale / 2f
        val halfHeight = height * imageFitScaleY * renderScale / 2f
        androidx.compose.ui.geometry.Rect(width / 2f + renderOffsetX - halfWidth,
            height / 2f + renderOffsetY - halfHeight, width / 2f + renderOffsetX + halfWidth,
            height / 2f + renderOffsetY + halfHeight)
    }) {
        enabled && !zoomLifecycleOpen && animationJob?.isActive != true && renderScale <= 1.02f
    }

    fun trace(name: String, detail: String) {
        if (diagnosticsKey.isNotEmpty()) {
            ViewerLoadMetrics.event(name, detail, imageKey = diagnosticsKey)
        }
    }

    // A frame changes only what is visible. Persisting every animation frame lets a
    // half-finished double tap leak into the page's saved transform and Pager reuse.
    fun renderFrame(scale: Float, offsetX: Float, offsetY: Float) {
        renderScale = scale
        renderOffsetX = offsetX
        renderOffsetY = offsetY
        onTransformFrame(scale, offsetX, offsetY)
    }

    fun beginZoomLifecycle() {
        if (!zoomLifecycleOpen) {
            zoomLifecycleOpen = true
            ViewerLoadMetrics.snapshotEvent(
                "PREVIEW_ZOOM_START",
                "gesture=$gestureScale,$gestureOffsetX,$gestureOffsetY " +
                    "render=$renderScale,$renderOffsetX,$renderOffsetY",
                imageKey = diagnosticsKey,
            )
            onZoomGestureStarted()
        }
    }

    fun endZoomLifecycle() {
        if (zoomLifecycleOpen) {
            zoomLifecycleOpen = false
            ViewerLoadMetrics.snapshotEvent(
                "PREVIEW_ZOOM_END",
                "gesture=$gestureScale,$gestureOffsetX,$gestureOffsetY " +
                    "render=$renderScale,$renderOffsetX,$renderOffsetY",
                imageKey = diagnosticsKey,
            )
            onZoomGestureEnded()
        }
    }

    LaunchedEffect(coordinateGeometry?.rotation?.busy) {
        if (coordinateGeometry?.rotation?.busy != true) return@LaunchedEffect
        animationJob?.cancelAndJoin()
        animationJob = null
        gestureScale = renderScale
        gestureOffsetX = renderOffsetX
        gestureOffsetY = renderOffsetY
        onTransformChanged(renderScale, renderOffsetX, renderOffsetY, false)
        endZoomLifecycle()
    }

    // SSIV can return ownership after a zoomed image has been shrunk back to fit or
    // below-fit. Synchronise both of this container's state representations while its
    // child layers are still hidden, then let the caller reveal the preview atomically.
    LaunchedEffect(transformSyncRevision) {
        if (transformSyncRevision <= 0) return@LaunchedEffect
        val runningAnimation = animationJob
        runningAnimation?.cancelAndJoin()
        if (animationJob === runningAnimation) animationJob = null
        val syncedScale = initialScale.coerceIn(safeMinScale, safeMaxScale)
        gestureScale = syncedScale
        gestureOffsetX = initialOffsetX
        gestureOffsetY = initialOffsetY
        doubleTapZoomedIntent = syncedScale > 1.01f
        renderFrame(syncedScale, initialOffsetX, initialOffsetY)
        animProgress.snapTo(1f)
        onTransformChanged(syncedScale, initialOffsetX, initialOffsetY, false)
        trace(
            "ZOOM_PREVIEW_EXTERNAL_SYNC",
            "revision=$transformSyncRevision transform=$syncedScale,$initialOffsetX,$initialOffsetY",
        )
        onExternalTransformSynced()
    }

    /**
     * Clamp offsets so image edges never leave the viewport.
     * When scale <= 1.0, offset is locked to (0, 0).
     *
     * At userScale=1.0 the image occupies:
     *   renderedW = containerW * imageFitScaleX
     *   renderedH = containerH * imageFitScaleY
     *
     * At userScale=s the rendered image is s times bigger:
     *   overflow_x = renderedW*s - containerW  → max pan = overflow/2
     *   overflow_y = renderedH*s - containerH  → max pan = overflow/2
     */
    fun clampOffset(scale: Float, rawX: Float, rawY: Float): Pair<Float, Float> {
        if (scale <= 1f) return 0f to 0f
        val w = containerSize.width.toFloat()
        val h = containerSize.height.toFloat()
        val maxX = (w * imageFitScaleX * scale - w).coerceAtLeast(0f) / 2f
        val maxY = (h * imageFitScaleY * scale - h).coerceAtLeast(0f) / 2f
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    var previousViewport by remember(diagnosticsKey) { mutableStateOf<Pair<IntSize, Float>?>(null) }
    var previousActualSize by remember(diagnosticsKey) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(containerSize, scaleToOriginal, enabled) {
        if (containerSize == IntSize.Zero) return@LaunchedEffect
        val geometry = containerSize to scaleToOriginal
        val old = previousViewport
        val viewportSize = coordinateGeometry?.let { IntSize(it.viewportWidth.toInt(), it.viewportHeight.toInt()) } ?: actualSize
        val contentTurn = coordinateGeometry != null && previousActualSize == viewportSize
        previousActualSize = viewportSize
        previousViewport = geometry
        if (!enabled || old == null || old == geometry) return@LaunchedEffect
        // Resizing changes fit scale, not the source-pixel scale of a zoomed image.
        // Keep fit/under-fit relative to the new viewport and clamp its pan bounds.
        val runningAnimation = animationJob
        runningAnimation?.cancelAndJoin()
        if (animationJob === runningAnimation) animationJob = null
        val resizedScale = (if (contentTurn) renderScale else previewScaleAfterResize(renderScale, old.second, scaleToOriginal))
            .coerceIn(safeMinScale, safeMaxScale)
        val offsetRatio = if (contentTurn && scaleToOriginal > 0f) old.second / scaleToOriginal else 1f
        val (x, y) = clampOffset(resizedScale, renderOffsetX * offsetRatio, renderOffsetY * offsetRatio)
        gestureScale = resizedScale
        gestureOffsetX = x
        gestureOffsetY = y
        doubleTapZoomedIntent = resizedScale > 1.01f
        renderFrame(resizedScale, x, y)
        onTransformChanged(resizedScale, x, y, false)
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged {
                actualSize = it
                trace(
                    "ZOOM_PREVIEW_SIZE",
                    "container=${it.width}x${it.height} fit=$imageFitScaleX,$imageFitScaleY " +
                        "range=$safeMinScale..$safeMaxScale original=$scaleToOriginal",
                )
            }
            // Tap / double-tap handler (separate pointerInput to avoid interference)
            .pointerInput(enabled, scaleToOriginal, safeMinScale, safeMaxScale) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onTap = {
                        doubleTapZoomedIntent = abs(renderScale - 1f) > 0.01f
                        onTap()
                    },
                    onDoubleTap = { position ->
                        val tapPosition = coordinateGeometry?.unmap(position) ?: position
                        // Reverse the previous logical target, but animate from the
                        // transform that is actually visible at this instant.
                        val currentScale = renderScale
                        val currentOffsetX = renderOffsetX
                        val currentOffsetY = renderOffsetY
                        val targetScale: Float
                        val targetOffsetX: Float
                        val targetOffsetY: Float

                        if (shouldDoubleTapReturnToFit(doubleTapZoomedIntent, currentScale)) {
                            targetScale = 1f
                            targetOffsetX = 0f
                            targetOffsetY = 0f
                        } else {
                            targetScale = scaleToOriginal.coerceIn(safeMinScale, safeMaxScale)
                            if (targetScale > 1.01f) {
                                beginZoomLifecycle()
                            }
                            val cx = containerSize.width / 2f
                            val cy = containerSize.height / 2f
                            val rawX = (cx - tapPosition.x) * (targetScale - 1f)
                            val rawY = (cy - tapPosition.y) * (targetScale - 1f)
                            val (clampedX, clampedY) = clampOffset(targetScale, rawX, rawY)
                            targetOffsetX = clampedX
                            targetOffsetY = clampedY
                        }

                        doubleTapZoomedIntent = targetScale > 1.01f
                        trace(
                            "ZOOM_PREVIEW_DOUBLE_TAP",
                            "tap=${tapPosition.x},${tapPosition.y} container=${containerSize.width}x${containerSize.height} " +
                                "from=$currentScale,$currentOffsetX,$currentOffsetY " +
                                "to=$targetScale,$targetOffsetX,$targetOffsetY " +
                                "fit=$imageFitScaleX,$imageFitScaleY",
                        )

                        val animSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow)
                        animationGeneration += 1
                        val generation = animationGeneration
                        animationJob?.cancel()
                        animationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            var completed = false
                            try {
                                trace(
                                    "ZOOM_PREVIEW_ANIMATION_START",
                                    "generation=$generation from=$currentScale,$currentOffsetX,$currentOffsetY " +
                                        "to=$targetScale,$targetOffsetX,$targetOffsetY",
                                )
                                animProgress.snapTo(0f)
                                animProgress.animateTo(1f, animSpec) {
                                    val fraction = value.coerceIn(0f, 1f)
                                    renderFrame(
                                        scale = currentScale + (targetScale - currentScale) * fraction,
                                        offsetX = currentOffsetX + (targetOffsetX - currentOffsetX) * fraction,
                                        offsetY = currentOffsetY + (targetOffsetY - currentOffsetY) * fraction,
                                    )
                                }
                                completed = true
                            } finally {
                                if (generation == animationGeneration) {
                                    val finalScale = if (completed) targetScale else renderScale
                                    val rawFinalOffsetX = if (completed) targetOffsetX else renderOffsetX
                                    val rawFinalOffsetY = if (completed) targetOffsetY else renderOffsetY
                                    val (finalOffsetX, finalOffsetY) = clampOffset(
                                        finalScale,
                                        rawFinalOffsetX,
                                        rawFinalOffsetY,
                                    )
                                    gestureScale = finalScale
                                    gestureOffsetX = finalOffsetX
                                    gestureOffsetY = finalOffsetY
                                    renderFrame(finalScale, finalOffsetX, finalOffsetY)
                                    onTransformChanged(finalScale, finalOffsetX, finalOffsetY, true)
                                    trace(
                                        "ZOOM_PREVIEW_ANIMATION_END",
                                        "generation=$generation gesture=$gestureScale,$gestureOffsetX,$gestureOffsetY " +
                                            "progress=${animProgress.value} " +
                                            "render=$renderScale,$renderOffsetX,$renderOffsetY",
                                    )
                                    endZoomLifecycle()
                                } else {
                                    trace(
                                        "ZOOM_PREVIEW_ANIMATION_STALE",
                                        "generation=$generation latest=$animationGeneration",
                                    )
                                }
                            }
                        }
                    }
                )
            }
            // Pinch-zoom and pan handler
            .pointerInput(
                enabled,
                safeMinScale,
                safeMaxScale,
                containerSize,
                imageFitScaleX,
                imageFitScaleY
            ) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    // Wait for the first finger down
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    onPointerStrokeActiveChanged(true)
                    var sample = 0
                    try {
                    trace(
                        "ZOOM_PREVIEW_POINTER_DOWN",
                            "pointer=${firstDown.id.value} at=${firstDown.position.x},${firstDown.position.y} " +
                                "gesture=$gestureScale,$gestureOffsetX,$gestureOffsetY " +
                            "progress=${animProgress.value} " +
                            "render=$renderScale,$renderOffsetX,$renderOffsetY",
                    )

                    // Touch-slop tracking
                    var pastTouchSlop = false
                    val touchSlop = viewConfiguration.touchSlop
                    var accumulatedZoom = 1f
                    var accumulatedPan = Offset.Zero

                    // Gesture lock state to prevent mid-gesture control handover to parent Pager
                    var isGestureLockedToPan = false
                    var gestureLockChecked = false
                    var zoomIntentDispatched = false
                    var pinchGestureClaimed = false
                    var endedBecauseConsumed = false
                    var lastSampleTraceTime = Long.MIN_VALUE

                    // Gesture event loop
                    var gestureActive = true
                    while (gestureActive) {
                        val event = awaitPointerEvent()
                        val hasMultiplePointers = event.changes.size >= 2

                        // Once a second pointer appears, this entire stroke belongs to zoom,
                        // including pointer-up and the remaining one-finger tail. Otherwise
                        // HorizontalPager can inherit the same pinch halfway through.
                        if (hasMultiplePointers) {
                            pinchGestureClaimed = true
                        }
                        if (pinchGestureClaimed) {
                            event.changes.forEach { it.consume() }
                        }

                        // A consumed single-finger stroke belongs to another recognizer. A
                        // claimed pinch remains ours even if the tap detector consumed a change.
                        if (event.changes.any { it.isConsumed } && !pinchGestureClaimed) {
                            endedBecauseConsumed = true
                            // The tap recognizer may consume DOWN before UP arrives. Keep
                            // preview ownership until the complete pointer stroke is over.
                            gestureActive = event.changes.any { it.pressed }
                            continue
                        }

                        val zoomChange = event.calculateZoom()
                        val rawPan = event.calculatePan()
                        val rawCentroid = event.calculateCentroid(useCurrent = false)
                        val panChange = coordinateGeometry?.unmap(rawPan, vector = true) ?: rawPan
                        val centroid = coordinateGeometry?.unmap(rawCentroid) ?: rawCentroid

                        if (!pastTouchSlop) {
                            accumulatedZoom *= zoomChange
                            accumulatedPan += panChange
                            val centroidSize = event.calculateCentroidSize(useCurrent = false)
                            val zoomMotion = abs(1f - accumulatedZoom) * centroidSize
                            val panMotion = accumulatedPan.getDistance()
                            if (zoomMotion > touchSlop || panMotion > touchSlop) {
                                pastTouchSlop = true
                                val runningAnimation = animationJob
                                if (runningAnimation?.isActive == true) {
                                    // Pointer-event scopes cannot suspend to join another Job.
                                    // Invalidate its generation first, then take over the exact
                                    // rendered frame synchronously. The stale finally block can
                                    // no longer persist a mismatched target or release ownership.
                                    animationGeneration += 1
                                    animationJob = null
                                    val takeoverScale = renderScale.coerceIn(safeMinScale, safeMaxScale)
                                    val (takeoverOffsetX, takeoverOffsetY) = clampOffset(
                                        takeoverScale,
                                        renderOffsetX,
                                        renderOffsetY,
                                    )
                                    gestureScale = takeoverScale
                                    gestureOffsetX = takeoverOffsetX
                                    gestureOffsetY = takeoverOffsetY
                                    renderFrame(takeoverScale, takeoverOffsetX, takeoverOffsetY)
                                    doubleTapZoomedIntent = takeoverScale > 1.01f
                                    zoomIntentDispatched = zoomLifecycleOpen
                                    runningAnimation.cancel()
                                    trace(
                                        "ZOOM_PREVIEW_ANIMATION_TAKEOVER",
                                        "generation=$animationGeneration transform=" +
                                            "$takeoverScale,$takeoverOffsetX,$takeoverOffsetY",
                                    )
                                }
                                trace(
                                    "ZOOM_PREVIEW_SLOP_CROSSED",
                                    "zoomMotion=$zoomMotion panMotion=$panMotion touchSlop=$touchSlop " +
                                        "pointers=${event.changes.size} centroid=${centroid.x},${centroid.y}",
                                )
                            }
                        }

                        if (pastTouchSlop) {
                            val isPinching = hasMultiplePointers
                            val newScale = (gestureScale * zoomChange).coerceIn(safeMinScale, safeMaxScale)
                            // The preview is already sufficient at and below fit-screen. Start
                            // the tiled layer only once the gesture actually needs detail above
                            // fit; shrinking must never cause a mid-gesture renderer handoff.
                            if (isPinching && newScale > 1.01f && !zoomIntentDispatched) {
                                zoomIntentDispatched = true
                                beginZoomLifecycle()
                            }

                            // Lock in the gesture consumer on the very first frame of panning motion
                            if (!gestureLockChecked && !isPinching) {
                                gestureLockChecked = true
                                if (newScale > 1.05f) {
                                    val w = containerSize.width.toFloat()
                                    val maxX = (w * imageFitScaleX * newScale - w).coerceAtLeast(0f) / 2f
                                    val atLeftEdge = gestureOffsetX >= maxX - 1f
                                    val atRightEdge = gestureOffsetX <= -maxX + 1f

                                    val isAtBoundaryForScroll = when {
                                        atLeftEdge && panChange.x > 0f -> true
                                        atRightEdge && panChange.x < 0f -> true
                                        else -> false
                                    }
                                    isGestureLockedToPan = !isAtBoundaryForScroll
                                } else {
                                    isGestureLockedToPan = false
                                }
                            }

                            val shouldConsume = if (isPinching) {
                                // Always consume pinch gestures
                                true
                            } else if (newScale <= 1.05f) {
                                // Not zoomed in → let Pager handle horizontal swipes
                                false
                            } else {
                                // Zoomed in → rely strictly on our gesture lock decision made at the start of the stroke
                                isGestureLockedToPan
                            }

                            if (shouldConsume) {
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) {
                                        change.consume()
                                    }
                                }
                            }

                            // Apply the transform regardless of consumption (so pinch still works visually)
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val prevScale = gestureScale
                                val scaleRatio = if (prevScale != 0f) newScale / prevScale else 1f

                                // Focal-point-aware offset calculation
                                val cx = containerSize.width / 2f
                                val cy = containerSize.height / 2f
                                val pivotX = centroid.x - cx
                                val pivotY = centroid.y - cy

                                val rawOffsetX = (gestureOffsetX - pivotX) * scaleRatio + pivotX + panChange.x
                                val rawOffsetY = (gestureOffsetY - pivotY) * scaleRatio + pivotY + panChange.y

                                val (clampedX, clampedY) = clampOffset(newScale, rawOffsetX, rawOffsetY)

                                sample += 1
                                val sampleTime = event.changes.firstOrNull()?.uptimeMillis ?: 0L
                                if (sample == 1 || sampleTime - lastSampleTraceTime >= 80L) {
                                    lastSampleTraceTime = sampleTime
                                    trace(
                                        "ZOOM_PREVIEW_SAMPLE",
                                        "sample=$sample pointers=${event.changes.size} pinch=$isPinching consume=$shouldConsume " +
                                            "centroid=${centroid.x},${centroid.y} zoomChange=$zoomChange " +
                                            "pan=${panChange.x},${panChange.y} scale=$prevScale->$newScale " +
                                            "offset=$gestureOffsetX,$gestureOffsetY raw=$rawOffsetX,$rawOffsetY " +
                                            "clamped=$clampedX,$clampedY",
                                    )
                                }
                                gestureScale = newScale
                                gestureOffsetX = clampedX
                                gestureOffsetY = clampedY

                                // Snap (no animation) during active gesture
                                renderFrame(newScale, clampedX, clampedY)
                            }
                        }

                        // Continue while any pointer is still down
                        gestureActive = event.changes.any { it.pressed }
                    }
                    if (sample > 0) {
                        renderFrame(gestureScale, gestureOffsetX, gestureOffsetY)
                        onTransformChanged(gestureScale, gestureOffsetX, gestureOffsetY, true)
                        doubleTapZoomedIntent = gestureScale > 1.01f
                    }
                    if (zoomIntentDispatched) {
                        endZoomLifecycle()
                    }
                    trace(
                        "ZOOM_PREVIEW_POINTER_END",
                        "samples=$sample consumed=$endedBecauseConsumed zoomIntent=$zoomIntentDispatched " +
                            "pinchClaimed=$pinchGestureClaimed " +
                            "gesture=$gestureScale,$gestureOffsetX,$gestureOffsetY " +
                            "render=$renderScale,$renderOffsetX,$renderOffsetY",
                    )
                    } finally {
                        onPointerStrokeActiveChanged(false)
                        if (animationJob?.isActive != true) {
                            onTransformChanged(renderScale, renderOffsetX, renderOffsetY, sample > 0)
                            endZoomLifecycle()
                        }
                    }
                }
            }
            .graphicsLayer {
                if (autoApplyTransformations) {
                    scaleX = renderScale
                    scaleY = renderScale
                    translationX = renderOffsetX
                    translationY = renderOffsetY
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
