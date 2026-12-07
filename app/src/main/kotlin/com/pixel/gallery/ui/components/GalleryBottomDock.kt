package com.pixel.gallery.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pixel.gallery.R
import com.pixel.gallery.model.MediaTypeFilter
import kotlin.math.roundToInt

internal val GalleryDockHeight = 64.dp
internal val GalleryDockMargin = 16.dp
private val DockFilterWidth = 224.dp
private val DockItemPadding = 8.dp
private val DockFilterGap = 4.dp
private val DockActionGap = 2.dp
private val DockActionMinWidth = 72.dp
private const val DockModeMillis = 220
private val DockAlignmentLines: Map<AlignmentLine, Int> = mapOf(
    MinimumInteractiveLeftAlignmentLine to 0,
    MinimumInteractiveTopAlignmentLine to 0,
)

private enum class GalleryDockMode { Navigation, Filter, Actions }

internal data class GalleryDockGeometry(
    val width: Float,
    val highlightLeft: Float,
    val highlightRight: Float,
    val verticalInset: Float,
) {
    // Highlight coordinates are relative to the center so width changes cannot move the anchor.
    fun interpolate(target: GalleryDockGeometry, fraction: Float): GalleryDockGeometry {
        val t = fraction.coerceIn(0f, 1f)
        return GalleryDockGeometry(
            width + (target.width - width) * t,
            highlightLeft + (target.highlightLeft - highlightLeft) * t,
            highlightRight + (target.highlightRight - highlightRight) * t,
            verticalInset + (target.verticalInset - verticalInset) * t,
        )
    }
}

private fun GalleryDockContent.mode() = when (this) {
    GalleryDockContent.Navigation -> GalleryDockMode.Navigation
    is GalleryDockContent.Filter -> GalleryDockMode.Filter
    is GalleryDockContent.Actions -> GalleryDockMode.Actions
}

class GalleryMediaFilter(
    val selected: MediaTypeFilter,
    val onSelect: (MediaTypeFilter) -> Unit,
)

internal sealed interface GalleryDockContent {
    data object Navigation : GalleryDockContent
    class Filter(val filter: GalleryMediaFilter) : GalleryDockContent
    class Actions(val actions: List<GalleryDockAction>, val mediaType: MediaTypeFilter?) : GalleryDockContent
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GalleryBottomDock(
    content: GalleryDockContent,
    tab: GalleryNavigationTab,
    navigationState: GalleryNavigationState,
    onNavigate: (GalleryNavigationTab) -> Unit,
    scrollBehavior: FloatingToolbarScrollBehavior,
    sheetOwnsDock: Boolean,
    sheetProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val powerSaveMode = rememberDockPowerSaveMode()
    LaunchedEffect(content.mode(), tab.side, powerSaveMode) {
        val offset = scrollBehavior.state.offset
        if (offset != 0f) {
            if (powerSaveMode) {
                scrollBehavior.state.offset = 0f
            } else {
                animate(offset, 0f, animationSpec = dockModeAnimation(false)) { value, _ ->
                    scrollBehavior.state.offset = value
                }
            }
        }
    }
    // Keep the transition and its single highlight mounted across navigation, filter and selection.
    key(powerSaveMode) {
        val transition = updateTransition(content.mode(), label = "Gallery dock mode")
        val navigationWeight = transition.animateFloat({ dockModeAnimation(powerSaveMode) }, label = "Dock navigation weight") {
            if (it == GalleryDockMode.Navigation) 1f else 0f
        }
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = modifier.graphicsLayer {
                val progress = sheetProgress()
                alpha = (1f - progress * 3.5f).coerceIn(0f, 1f)
                translationY = 22.dp.toPx() * progress
                translationX = navigationState.drift.dp.toPx() * navigationWeight.value
                scaleX = 1f - .12f * progress
                scaleY = scaleX
            },
            contentPadding = PaddingValues(0.dp),
            scrollBehavior = scrollBehavior,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
        ) {
            GalleryDockAnimatedContent(content, tab, navigationState, onNavigate, sheetOwnsDock,
                powerSaveMode, transition, navigationWeight)
        }
    }
}

@Composable
private fun rememberDockPowerSaveMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    var enabled by remember(powerManager) { mutableStateOf(powerManager?.isPowerSaveMode == true) }
    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                enabled = powerManager?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        enabled = powerManager?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return enabled
}

private fun <T> dockModeAnimation(powerSaveMode: Boolean): FiniteAnimationSpec<T> =
    if (powerSaveMode) snap() else tween(DockModeMillis)

@Composable
private fun GalleryDockAnimatedContent(
    content: GalleryDockContent,
    tab: GalleryNavigationTab,
    navigationState: GalleryNavigationState,
    onNavigate: (GalleryNavigationTab) -> Unit,
    sheetOwnsDock: Boolean,
    powerSaveMode: Boolean,
    transition: Transition<GalleryDockMode>,
    navigationWeight: State<Float>,
) {
    val mode = content.mode()
    val colors = MaterialTheme.colorScheme
    val actionsWeight = transition.animateFloat({ dockModeAnimation(powerSaveMode) }, label = "Dock actions weight") {
        if (it == GalleryDockMode.Actions) 1f else 0f
    }
    val filterSelection = when (content) {
        GalleryDockContent.Navigation -> null
        is GalleryDockContent.Filter -> content.filter.selected
        is GalleryDockContent.Actions -> content.mediaType
    }
    var retainedFilter by remember { mutableStateOf(filterSelection ?: MediaTypeFilter.IMAGES) }
    SideEffect { filterSelection?.let { retainedFilter = it } }
    val highlightSlot = animateFloatAsState(
        (filterSelection ?: retainedFilter).ordinal.toFloat(),
        dockModeAnimation(powerSaveMode),
        label = "Dock filter slot",
    )
    val activeActions = (content as? GalleryDockContent.Actions)?.actions
    var retainedActions by remember { mutableStateOf(activeActions.orEmpty()) }
    SideEffect { if (activeActions != null) retainedActions = activeActions }

    BoxWithConstraints {
        val maxDockWidth = constraints.maxWidth
        val density = LocalDensity.current
        val navigationLayout = rememberGalleryNavigationLayout(tab, navigationState, maxDockWidth, powerSaveMode)
        val textMeasurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelSmall
        val actions = activeActions ?: retainedActions
        val labels = actions.map { it.shortLabel }
        val actionWidth = remember(textMeasurer, labelStyle, labels, density) {
            val labelWidth = labels.maxOfOrNull { textMeasurer.measure(AnnotatedString(it), labelStyle).size.width } ?: 0
            with(density) {
                val slot = maxOf(DockActionMinWidth, labelWidth.toDp() + 12.dp)
                (2 * DockItemPadding.value + slot.value * labels.size + DockActionGap.value * (labels.size - 1).coerceAtLeast(0)).dp
            }
        }
        val targetActionWidth = with(density) { actionWidth.toPx().coerceAtMost(maxDockWidth.toFloat()) }
        val actionsOnly = transition.currentState == GalleryDockMode.Actions && mode == GalleryDockMode.Actions
        val actionWidthState = animateFloatAsState(
            targetActionWidth,
            if (actionsOnly) dockModeAnimation(powerSaveMode) else snap(),
            label = "Dock action row width",
        )
        val pad = with(density) { DockItemPadding.toPx() }
        val gap = with(density) { DockFilterGap.toPx() }
        val filterWidth = with(density) { DockFilterWidth.toPx().coerceAtMost(maxDockWidth.toFloat()) }
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f

        fun geometry(): GalleryDockGeometry {
            val action = actionsWeight.value.coerceIn(0f, 1f)
            val navigation = navigationWeight.value.coerceIn(0f, 1f).coerceAtMost(1f - action)
            val dockWidth = if (actionsOnly) actionWidthState.value else targetActionWidth
            val actionGeometry = GalleryDockGeometry(dockWidth, -dockWidth / 2f, dockWidth / 2f, 0f)
            if (action == 1f) return actionGeometry
            val buttonWidth = ((filterWidth - 2f * pad - 2f * gap) / 3f).coerceAtLeast(0f)
            val center = (highlightSlot.value - 1f) * (buttonWidth + gap) * direction
            var browseGeometry = GalleryDockGeometry(filterWidth, center - buttonWidth / 2f, center + buttonWidth / 2f, pad)
            if (navigation > 0f) {
                val root = navigationLayout.value
                val rootLeft = root.pillLeft - root.width / 2f
                val rootGeometry = GalleryDockGeometry(root.width, rootLeft, rootLeft + root.pillWidth, pad)
                browseGeometry = browseGeometry.interpolate(rootGeometry, navigation / (1f - action))
            }
            return browseGeometry.interpolate(actionGeometry, action)
        }

        transition.AnimatedContent(
            modifier = Modifier
                .clip(CircleShape)
                .drawBehind {
                    val bounds = geometry()
                    val left = size.width / 2f + bounds.highlightLeft
                    val right = size.width / 2f + bounds.highlightRight
                    val inset = bounds.verticalInset
                    drawRoundRect(
                        color = colors.primaryContainer,
                        topLeft = Offset(left, inset),
                        size = Size((right - left).coerceAtLeast(0f), (size.height - 2f * inset).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius((size.height / 2f - inset).coerceAtLeast(0f)),
                    )
                }
                .layout { measurable, constraints ->
                    // Content is measured at its natural width; only the common outer geometry is animated.
                    // Removing the outgoing content cannot change the outer size or the highlight.
                    val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val width = constraints.constrainWidth(geometry().width.roundToInt())
                    val height = GalleryDockHeight.roundToPx()
                    // The dock already owns its padding and 48 dp button height. Do not let
                    // the toolbar interpret the centered outgoing/incoming buttons' alignment
                    // lines as extra touch-target padding while the dock changes width.
                    layout(width, height, alignmentLines = DockAlignmentLines) {
                        child.place((width - child.width) / 2, (height - child.height) / 2)
                    }
                },
            contentAlignment = Alignment.Center,
            transitionSpec = {
                if (powerSaveMode) {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                } else {
                    (fadeIn(tween(130, delayMillis = 50)) togetherWith fadeOut(tween(85))).using(null)
                }
            },
        ) { displayed ->
            val activeContent = content.takeIf { displayed == mode }
            var retainedContent by remember { mutableStateOf(activeContent) }
            SideEffect { if (activeContent != null) retainedContent = activeContent }
            val interactive = activeContent != null && !sheetOwnsDock
            Box(
                // Both fades use the same centered measurement space. Otherwise
                // AnimatedContent can change its internal alignment when the wider
                // incoming row is first measured, before the outer width starts moving.
                Modifier.fillMaxWidth().then(
                    if (interactive) Modifier else Modifier
                        .clearAndSetSemantics { }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        },
                ),
                contentAlignment = Alignment.Center,
            ) {
                when (val shown = activeContent ?: retainedContent) {
                    GalleryDockContent.Navigation -> RevealGalleryNavigation(tab, navigationState, navigationLayout,
                        onSelect = { if (interactive) onNavigate(it) }, enabled = interactive)
                    is GalleryDockContent.Filter -> GalleryFilterButtons(shown.filter, interactive)
                    is GalleryDockContent.Actions -> GalleryActionButtons(shown.actions, interactive, powerSaveMode, actionWidth)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun GalleryFilterButtons(filter: GalleryMediaFilter, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val types = MediaTypeFilter.entries
    Row(
        Modifier.width(DockFilterWidth).height(GalleryDockHeight).padding(DockItemPadding).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(DockFilterGap),
    ) {
        types.forEach { type ->
            val selected = filter.selected == type
            val text = stringResource(
                when (type) {
                    MediaTypeFilter.ALL -> R.string.media_type_all
                    MediaTypeFilter.IMAGES -> R.string.media_type_images
                    MediaTypeFilter.VIDEOS -> R.string.media_type_videos
                },
            )
            val icon = when (type) {
                MediaTypeFilter.ALL -> Icons.Outlined.GridView
                MediaTypeFilter.IMAGES -> Icons.Outlined.Image
                MediaTypeFilter.VIDEOS -> Icons.Outlined.Videocam
            }
            val foreground = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            Surface(
                color = Color.Transparent,
                contentColor = foreground,
                shape = CircleShape,
                modifier = Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .selectable(selected, enabled = enabled, role = Role.RadioButton) {
                        if (!selected) filter.onSelect(type)
                    }
                    .semantics { contentDescription = text },
            ) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, Modifier.size(19.dp))
                    DockLabel(text)
                }
            }
        }
    }
}

@Composable
private fun GalleryActionButtons(actions: List<GalleryDockAction>, enabled: Boolean, powerSaveMode: Boolean, width: Dp) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.width(width).height(GalleryDockHeight).padding(DockItemPadding),
        horizontalArrangement = Arrangement.spacedBy(DockActionGap),
    ) {
        actions.forEach { action ->
            val interactions = remember { MutableInteractionSource() }
            val pressed by interactions.collectIsPressedAsState()
            val radius by animateDpAsState(
                if (pressed) 12.dp else 24.dp,
                if (powerSaveMode) snap() else GalleryMotion.layout(),
                label = "Dock action press",
            )
            val foreground = colors.onPrimaryContainer
            val background = if (action.checked) foreground.copy(alpha = .14f) else Color.Transparent
            val pressOpacity by animateFloatAsState(
                if (pressed) .12f else 0f,
                if (powerSaveMode) snap() else tween(if (pressed) 90 else 150),
                label = "Dock action press color",
            )
            Surface(
                onClick = action.onClick,
                enabled = enabled && action.enabled && !action.showProgress,
                modifier = Modifier.weight(1f).fillMaxHeight().semantics {
                    contentDescription = action.label
                },
                interactionSource = interactions,
                shape = RoundedCornerShape(radius),
                color = foreground.copy(alpha = pressOpacity).compositeOver(background),
                contentColor = if (action.enabled) foreground else foreground.copy(alpha = .38f),
            ) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (action.showProgress) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Box(Modifier.size(21.dp), contentAlignment = Alignment.Center) { action.icon() }
                    DockLabel(action.shortLabel, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun DockLabel(label: String, maxLines: Int = 1) {
    Text(
        label,
        modifier = Modifier.clearAndSetSemantics { },
        style = MaterialTheme.typography.labelSmall,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}
