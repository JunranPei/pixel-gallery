package com.pixel.gallery.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pixel.gallery.R
import com.pixel.gallery.model.MediaTypeFilter

internal val GalleryDockHeight = 64.dp
internal val GalleryDockMargin = 16.dp
private val DockFilterWidth = 224.dp
private val DockItemPadding = 8.dp
private val DockFilterGap = 4.dp
private const val DockModeMillis = 220

private enum class GalleryDockMode { Navigation, Filter, Actions }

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
    val navigationMode = content == GalleryDockContent.Navigation
    val powerSaveMode = rememberDockPowerSaveMode()
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.graphicsLayer {
            val progress = sheetProgress()
            alpha = (1f - progress * 3.5f).coerceIn(0f, 1f)
            translationY = 22.dp.toPx() * progress
            translationX = if (navigationMode) navigationState.drift.dp.toPx() else 0f
            scaleX = 1f - .12f * progress
            scaleY = scaleX
        },
        contentPadding = PaddingValues(0.dp),
        scrollBehavior = scrollBehavior.takeIf { navigationMode && tab.side == 0 },
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
    ) {
        key(powerSaveMode) {
            GalleryDockAnimatedContent(content, tab, navigationState, onNavigate, sheetOwnsDock, powerSaveMode)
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
) {
    val mode = when (content) {
        GalleryDockContent.Navigation -> GalleryDockMode.Navigation
        is GalleryDockContent.Filter -> GalleryDockMode.Filter
        is GalleryDockContent.Actions -> GalleryDockMode.Actions
    }
    val colors = MaterialTheme.colorScheme
    // Action payloads change with selection counts. Only a mode change starts this transition.
    val transition = updateTransition(mode, label = "Gallery dock mode")
    val highlightExpansion by transition.animateFloat({ dockModeAnimation(powerSaveMode) }, label = "Dock highlight expansion") {
        if (it == GalleryDockMode.Filter) 0f else 1f
    }
    val highlightOpacity by transition.animateFloat({ dockModeAnimation(powerSaveMode) }, label = "Dock highlight visibility") {
        if (it == GalleryDockMode.Navigation) 0f else 1f
    }
    val filterSelection = when (content) {
        GalleryDockContent.Navigation -> null
        is GalleryDockContent.Filter -> content.filter.selected
        is GalleryDockContent.Actions -> content.mediaType
    }
    val highlightSlot by animateFloatAsState(
        (filterSelection ?: MediaTypeFilter.IMAGES).ordinal.toFloat(),
        dockModeAnimation(powerSaveMode),
        label = "Dock highlight filter slot",
    )
    transition.AnimatedContent(
        modifier = Modifier.drawBehind {
            val opacity = highlightOpacity
            if (opacity <= 0f) return@drawBehind
            val expansion = highlightExpansion.coerceIn(0f, 1f)
            if (expansion == 1f) {
                drawRoundRect(colors.secondaryContainer.copy(alpha = opacity), cornerRadius = CornerRadius(size.height / 2f))
                return@drawBehind
            }
            val color = if (expansion == 0f) colors.primaryContainer else lerp(colors.primaryContainer, colors.secondaryContainer, expansion)
            val collapsed = 1f - expansion
            val padding = DockItemPadding.toPx()
            val gap = DockFilterGap.toPx()
            val count = MediaTypeFilter.entries.size
            val filterWidth = minOf(size.width, DockFilterWidth.toPx())
            val buttonWidth = ((filterWidth - 2 * padding - (count - 1) * gap) / count).coerceAtLeast(0f)
            val direction = if (layoutDirection == LayoutDirection.Ltr) 1 else -1
            val centerOffset = (highlightSlot - (count - 1) / 2f) * (buttonWidth + gap) * collapsed * direction
            val width = size.width - (size.width - buttonWidth) * collapsed
            val insetY = minOf(padding, size.height / 2f) * collapsed
            val height = size.height - 2 * insetY
            drawRoundRect(
                color = color.copy(alpha = opacity),
                topLeft = Offset((size.width - width) / 2f + centerOffset, insetY),
                size = Size(width, height),
                cornerRadius = CornerRadius(height / 2f),
            )
        },
        contentAlignment = Alignment.Center,
        transitionSpec = {
            if (powerSaveMode) {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            } else {
                (fadeIn(tween(130, delayMillis = 50)) togetherWith fadeOut(tween(85)))
                    .using(SizeTransform { _, _ -> tween(DockModeMillis) })
            }
        },
    ) { displayed ->
        val activeContent = content.takeIf { displayed == mode }
        var retainedContent by remember { mutableStateOf(activeContent) }
        SideEffect { if (activeContent != null) retainedContent = activeContent }
        val interactive = activeContent != null && !sheetOwnsDock
        Box(
            if (interactive) Modifier else Modifier
                .clearAndSetSemantics { }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when (val shown = activeContent ?: retainedContent) {
                GalleryDockContent.Navigation -> RevealGalleryNavigation(tab, navigationState,
                    onSelect = { if (interactive) onNavigate(it) }, enabled = interactive)
                is GalleryDockContent.Filter -> GalleryFilterButtons(shown.filter, interactive)
                is GalleryDockContent.Actions -> GalleryActionButtons(shown.actions, interactive, powerSaveMode)
                null -> Unit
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
private fun GalleryActionButtons(actions: List<GalleryDockAction>, enabled: Boolean, powerSaveMode: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.width((16 + actions.size * 58).dp).height(GalleryDockHeight).padding(DockItemPadding),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        actions.forEach { action ->
            val interactions = remember { MutableInteractionSource() }
            val pressed by interactions.collectIsPressedAsState()
            val radius by animateDpAsState(
                if (pressed) 12.dp else 24.dp,
                if (powerSaveMode) snap() else GalleryMotion.layout(),
                label = "Dock action press",
            )
            val foreground = if (action.checked) colors.onPrimaryContainer else colors.onSecondaryContainer
            val background = if (action.checked) colors.primaryContainer else Color.Transparent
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
                    DockLabel(action.shortLabel)
                }
            }
        }
    }
}

@Composable
private fun DockLabel(label: String) {
    Text(
        label,
        modifier = Modifier.clearAndSetSemantics { },
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}
