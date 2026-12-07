package com.pixel.gallery.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

@Stable
internal class PopupMotionState(private val parent: PopupMotionState?, initialFraction: Float) {
    var fraction by mutableFloatStateOf(initialFraction)
    var opening by mutableStateOf(true)
    var requested by mutableStateOf(true)
    var sheetPlaced by mutableStateOf(false)
    val interactive: Boolean get() = requested && parent?.interactive != false
    val displayedFraction: Float get() = fraction * (parent?.displayedFraction ?: 1f)
}

internal val LocalPopupMotion = staticCompositionLocalOf<PopupMotionState?> { null }

/** Keep only the outgoing popup payload until its exit finishes; no idle animation. */
@Composable
fun <T : Any> PopupPresence(
    value: T?,
    waitForSheetPlacement: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    var retained by remember { mutableStateOf(value) }
    val parent = LocalPopupMotion.current
    val motion = remember(parent) {
        // A child arriving with its parent shares that entrance. A new popup
        // inside an already settled parent still needs its own entrance.
        PopupMotionState(parent, if (parent != null && value != null && parent.fraction != 1f) 1f else 0f)
    }
    val visible = value != null
    SideEffect {
        if (value != null) retained = value
        motion.requested = visible
    }
    LaunchedEffect(visible) {
        if (!visible && retained == null) return@LaunchedEffect
        val from = motion.fraction
        motion.opening = visible
        val target = if (visible) 1f else 0f
        if (from != target) {
            if (visible && waitForSheetPlacement) {
                snapshotFlow { motion.sheetPlaced }.first { it }
                withFrameNanos { }
                animateSheetEntrance(from) { motion.fraction = it }
            } else {
                animate(0f, 1f, animationSpec = tween(
                    if (visible) OverflowMotion.OpenMillis else OverflowMotion.CloseMillis,
                    easing = LinearEasing,
                )) { progress, _ ->
                    val response = OverflowMotion.responseFraction(progress, visible)
                    motion.fraction = from + (target - from) * response
                }
            }
        }
        motion.fraction = target
        if (!visible) {
            motion.sheetPlaced = false
            retained = null
        }
    }
    (value ?: retained)?.let { payload ->
        CompositionLocalProvider(LocalPopupMotion provides motion) { content(payload) }
    }
}

@Composable
fun PopupPresence(
    visible: Boolean,
    waitForSheetPlacement: Boolean = false,
    content: @Composable () -> Unit,
) {
    PopupPresence(Unit.takeIf { visible }, waitForSheetPlacement) { content() }
}

private suspend fun animateSheetEntrance(from: Float, onFrame: (Float) -> Unit) {
    val clock = checkNotNull(coroutineContext[MonotonicFrameClock])
    var lastTime = -1L
    var animationTime = 0L
    // Long layout or draw frames must not consume most of the entrance in one step.
    val sheetClock = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
            clock.withFrameNanos { time ->
                animationTime = if (lastTime < 0L) {
                    time
                } else {
                    animationTime + (time - lastTime).coerceIn(1L, 24_000_000L)
                }
                lastTime = time
                onFrame(animationTime)
            }
    }
    withContext(sheetClock) {
        animate(from, 1f, animationSpec = tween(300, easing = FastOutSlowInEasing)) { value, _ ->
            onFrame(value)
        }
    }
}

@Composable
internal fun PopupDialogWindow() {
    val motion = LocalPopupMotion.current ?: return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val dim = remember(window) { window.attributes.dimAmount }
    DisposableEffect(window) {
        // The content owns both transitions. Disable the platform's extra fade.
        window.setWindowAnimations(0)
        window.setDimAmount(dim * motion.displayedFraction.coerceIn(0f, 1f))
        onDispose { }
    }
    LaunchedEffect(window, motion) {
        snapshotFlow { motion.displayedFraction.coerceIn(0f, 1f) }.collect { window.setDimAmount(dim * it) }
    }
}

@Composable
internal fun GalleryPopupDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val motion = LocalPopupMotion.current
    Dialog(onDismissRequest = { if (motion?.interactive != false) onDismissRequest() }, properties = properties) {
        PopupDialogWindow()
        content()
    }
}

/** Layer-only updates preserve text measurement and child composition while animating. */
@Composable
internal fun Modifier.popupMotion(
    origin: TransformOrigin = TransformOrigin.Center,
    slideFromBottom: Boolean = false,
): Modifier {
    val motion = LocalPopupMotion.current ?: return this
    return graphicsLayer {
        val fraction = motion.displayedFraction
        alpha = if (slideFromBottom) 1f else fraction.coerceIn(0f, 1f)
        translationY = if (slideFromBottom) size.height * (1f - fraction) else 0f
        scaleX = if (slideFromBottom) 1f else .92f + .08f * fraction
        scaleY = scaleX
        transformOrigin = origin
    }.then(if (motion.interactive) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    })
}
