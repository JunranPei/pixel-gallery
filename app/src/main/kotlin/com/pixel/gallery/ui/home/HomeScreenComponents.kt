package com.pixel.gallery.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.PlayArrow
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.pixel.gallery.data.local.entity.MediaEntry
import com.pixel.gallery.model.Album
import com.pixel.gallery.ui.theme.EmphasizedTypography
import com.pixel.gallery.ui.theme.ExpressiveShapes
import com.pixel.gallery.ui.components.GalleryOverflowMenu
import com.pixel.gallery.ui.components.GalleryMenuRow
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.ui.graphics.graphicsLayer
import com.pixel.gallery.ui.utils.photoGridDragSelect
import com.pixel.gallery.ui.utils.pinchToZoomColumns
import com.pixel.gallery.ui.viewmodel.PhotosViewModel.GridItem
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.ui.platform.LocalContext
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import com.pixel.gallery.glide.AvesAppGlideModule
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import com.bumptech.glide.load.DecodeFormat
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.pixel.gallery.R
import com.pixel.gallery.ui.viewer.viewerThumbnailAnchor
import com.pixel.gallery.ui.viewer.viewerTransitionKey
import com.pixel.gallery.ui.quicksort.quickSortGridPresentation
import com.pixel.gallery.ui.quicksort.QuickSortUiConfig
import com.pixel.gallery.ui.quicksort.QuickSortGestureState
import com.pixel.gallery.ui.quicksort.QuickSortDock
import com.pixel.gallery.ui.quicksort.QuickSortPhotoDragPreview
import com.pixel.gallery.ui.quicksort.quickSortPhotoGestures
import com.pixel.gallery.ui.quicksort.quickSortGestureArbitration
import com.pixel.gallery.ui.quicksort.QuickSortGridPresentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first



@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun PhotosScreen(
    items: List<GridItem>,
    onNavigateToViewer: (Long) -> Unit,
    selectedIds: Set<Long> = emptySet(),
    onSelectionChange: (Set<Long>) -> Unit = {},
    onToggleSelection: (Long) -> Unit = {},
    columns: Int = 4,
    onColumnsChange: (Int) -> Unit = {},
    bottomPadding: Dp = 0.dp,
    state: LazyGridState = rememberLazyGridState(),
    emptyMessage: String? = null,
    quickSort: QuickSortUiConfig? = null,
    positionLabels: List<String?>? = null,
    selectionMode: Boolean = selectedIds.isNotEmpty(),
    gridContextKey: Any? = null,
    retainMovedItems: Boolean = false,
    scrollbarBottomPadding: Dp = bottomPadding,
) {
    val ordinaryMove = com.pixel.gallery.ui.quicksort.LocalMoveGridPresentation.current
    val retainedSelectionMode = com.pixel.gallery.ui.quicksort.LocalMediaSelectionMode.current
    val presentationSession = quickSort?.sessionKey ?: ordinaryMove?.sessionKey
    val holdBatches = quickSort != null || ordinaryMove != null
    var sessionSlots by remember(presentationSession, holdBatches, gridContextKey) {
        mutableStateOf(if (holdBatches) items else emptyList())
    }
    SideEffect { if (holdBatches && sessionSlots.isEmpty() && items.isNotEmpty()) sessionSlots = items }
    var isFastScrolling by remember { mutableStateOf(false) }
    var isScrollbarDragging by remember { mutableStateOf(false) }
    var gridTouchActive by remember { mutableStateOf(false) }
    val quickSortGestures = remember { QuickSortGestureState() }
    var removedPaths by remember(presentationSession) { mutableStateOf(emptySet<String>()) }
    val completedPaths = quickSort?.completedBatchPaths ?: ordinaryMove?.completedBatchPaths.orEmpty()
    val relocatedEntries = quickSort?.relocatedEntries ?: ordinaryMove?.relocatedEntries.orEmpty()
    LaunchedEffect(completedPaths, gridTouchActive, quickSortGestures.busy, state.isScrollInProgress) {
        if (!gridTouchActive && !quickSortGestures.busy && !state.isScrollInProgress) removedPaths = completedPaths
    }
    val heldItems = quickSort?.heldItems ?: ordinaryMove?.heldItems ?: com.pixel.gallery.model.QuickSortBatchHold()
    val heldPaths = remember(heldItems.paths, completedPaths, removedPaths) {
        heldItems.paths + (completedPaths - removedPaths)
    }
    var presentation by remember(presentationSession, holdBatches, gridContextKey) {
        mutableStateOf(if (holdBatches) QuickSortGridPresentation(sessionSlots, emptySet()) else null,
            referentialEqualityPolicy())
    }
    LaunchedEffect(sessionSlots, items, holdBatches, removedPaths, heldPaths, retainMovedItems, relocatedEntries) {
        if (!holdBatches) {
            presentation = null
            return@LaunchedEffect
        }
        val before = presentation
        val next = withContext(Dispatchers.Default) {
            quickSortGridPresentation(sessionSlots, items, removedPaths, heldPaths,
                retainMovedItems, relocatedEntries).let {
                if (it == before) before else it
            }
        }
        if (next !== before) {
            // Mapping a large library may finish after another stroke has begun.
            snapshotFlow { !gridTouchActive && !quickSortGestures.busy && !state.isScrollInProgress }.first { it }
            presentation = next
        }
    }
    val displayedPresentation = presentation
    val displayedItems = displayedPresentation?.items ?: items
    val gridItemKey: (Int) -> Any = { index ->
        when (val item = displayedItems[index]) {
            is GridItem.Header -> "header_${item.title}_${item.timestamp}"
            is GridItem.Photo -> displayedPresentation?.let { it.keys?.get(index) ?: "photo_${item.entry.path}" }
                ?: item.entry.contentId
        }
    }
    val unavailableIds = displayedPresentation?.unavailableIds.orEmpty()
    var gridOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var dockHeightPx by remember { mutableIntStateOf(0) }
    val dockHeight = with(LocalDensity.current) { dockHeightPx.toDp() }
    val effectiveBottomPadding = bottomPadding + (quickSort?.dockBottomInset ?: 0.dp) +
        com.pixel.gallery.ui.quicksort.LocalSelectionPanelInset.current
    val effectiveScrollbarBottomPadding = scrollbarBottomPadding + (quickSort?.dockBottomInset ?: 0.dp) +
        com.pixel.gallery.ui.quicksort.LocalSelectionPanelInset.current
    val gridSidePadding = 4.dp
    val gridSidePaddingPx = with(LocalDensity.current) { gridSidePadding.roundToPx().toFloat() }
    val movingIds = remember(heldItems.ids, presentation?.pendingIds) { heldItems.ids + presentation?.pendingIds.orEmpty() }
    val reservedIds = remember(movingIds, unavailableIds) { movingIds + unavailableIds }
    LaunchedEffect(reservedIds) {
        if (selectedIds.any { it in reservedIds }) onSelectionChange(selectedIds - reservedIds)
    }
    val quickSortBusy = quickSort != null && quickSortGestures.busy
    val idsByIndex = remember(displayedItems, quickSort != null) {
        if (quickSort != null) PhotoGridItemIds(displayedItems) else emptyList()
    }
    SideEffect { quickSortGestures.scrollbarDragging = isScrollbarDragging }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag) {
                    isFastScrolling = false
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (java.lang.Math.abs(available.y) > 15000f) {
                    isFastScrolling = true
                }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(state.isScrollInProgress) {
        if (!state.isScrollInProgress) {
            isFastScrolling = false
        }
    }

    val scrollbarPositionLabels = positionLabels?.takeIf { !holdBatches } ?: remember(displayedItems) {
        var currentDateLabel: String? = null
        List(displayedItems.size) { index ->
            when (val item = displayedItems[index]) {
                is GridItem.Header -> {
                    currentDateLabel = item.title
                    item.title
                }
                is GridItem.Photo -> currentDateLabel
            }
        }
    }
    val scrollbarPositionLabelProvider = remember(scrollbarPositionLabels) {
        { index: Int -> scrollbarPositionLabels.getOrNull(index) }
    }

    val restoredGrid = com.pixel.gallery.ui.viewer.LocalRestoredGridContent.current
    SideEffect {
        if (restoredGrid?.isWaiting == true) restoredGrid.presentedData = items
        if (restoredGrid?.isWaiting == true) restoredGrid.visibleImageCount = {
            val layout = state.layoutInfo
            if (layout.totalItemsCount != displayedItems.size || layout.viewportSize.height == 0 ||
                (displayedItems.isNotEmpty() && layout.visibleItemsInfo.isEmpty())) null
            else layout.visibleItemsInfo.count { displayedItems.getOrNull(it.index) is GridItem.Photo }
        }
    }
    Box(modifier = Modifier.fillMaxSize()
        .then(if (quickSort != null) Modifier.clipToBounds() else Modifier)
        .then(if (quickSort != null) Modifier.quickSortGestureArbitration(quickSortGestures) else Modifier)
        .then(if (holdBatches) Modifier.pointerInput(presentationSession) {
            try {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    gridTouchActive = true
                    do { val event = awaitPointerEvent(PointerEventPass.Final) }
                    while (event.changes.any { it.pressed })
                    gridTouchActive = false
                }
            } finally { gridTouchActive = false }
        } else Modifier)
        .onGloballyPositioned { quickSortGestures.containerBounds = it.boundsInWindow() }
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            userScrollEnabled = !quickSortBusy,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { gridOriginInWindow = it.positionInWindow() }
                .nestedScroll(nestedScrollConnection)
                .then(
                    if (quickSort == null) {
                        Modifier.photoGridDragSelect(
                            gridState = state,
                            items = displayedItems,
                            selectedIds = selectedIds,
                            onSelectionChange = { onSelectionChange(it.removeAll(reservedIds)) },
                            photoId = { (it as? GridItem.Photo)?.entry?.contentId },
                            itemKey = gridItemKey,
                            leftContentPaddingPx = gridSidePaddingPx,
                        )
                    } else {
                        Modifier.quickSortPhotoGestures(
                            gridState = state,
                            idsByIndex = idsByIndex,
                            selectedIds = selectedIds,
                            onSelectionChange = onSelectionChange,
                            config = quickSort.copy(reservedIds = reservedIds),
                            gestures = quickSortGestures,
                            gridOriginInWindow = gridOriginInWindow,
                            scrollbarDragging = isScrollbarDragging,
                            leftContentPaddingPx = gridSidePaddingPx,
                        )
                    },
                )
                .pinchToZoomColumns(
                    currentColumns = columns,
                    onColumnsChange = onColumnsChange,
                    minColumns = 2,
                    maxColumns = 6,
                    isEnabled = { quickSort == null || !quickSortGestures.busy },
                ),
            contentPadding = PaddingValues(
                start = gridSidePadding,
                top = 4.dp + if (quickSort?.dockTop == true) dockHeight + 16.dp else 0.dp,
                end = gridSidePadding,
                    bottom = effectiveBottomPadding + when {
                    quickSort == null -> 80.dp
                    !quickSort.dockTop -> dockHeight + 24.dp
                    else -> 4.dp
                },
            ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(
                count = displayedItems.size,
                key = gridItemKey,
                contentType = { index -> if (displayedItems[index] is GridItem.Header) "header" else "photo" },
                span = { index ->
                    when (displayedItems[index]) {
                        is GridItem.Header -> androidx.compose.foundation.lazy.grid.GridItemSpan(columns)
                        is GridItem.Photo -> androidx.compose.foundation.lazy.grid.GridItemSpan(1)
                    }
                }
            ) { index ->
                when (val item = displayedItems[index]) {
                    is GridItem.Header -> {
                        val headerPhotos = remember(index, displayedItems) {
                            PhotoGridHeaderRange(displayedItems, index)
                        }
                        val isHeaderSelected = remember(headerPhotos, selectedIds, reservedIds) {
                            headerPhotos.isSelected(selectedIds, reservedIds)
                        }
                        val isSelectionMode = selectionMode || retainedSelectionMode || quickSort != null
                        
                        DateHeader(
                            title = item.title,
                            isSelectionMode = isSelectionMode,
                            isSelected = isHeaderSelected,
                            onToggleSelection = {
                                if (!quickSortBusy) {
                                    onSelectionChange(headerPhotos.toggleSelection(selectedIds, reservedIds))
                                }
                            }
                        )
                    }
                    is GridItem.Photo -> {
                        val media = item.entry
                        val isSelected = selectedIds.contains(media.contentId)
                        val isSelectionMode = selectionMode || retainedSelectionMode || quickSort != null
                        val isReserved = media.contentId in reservedIds
                        val onPhotoClick: () -> Unit = {
                            if (!isReserved && !quickSortBusy) {
                                if (isSelectionMode) {
                                    onToggleSelection(media.contentId)
                                } else {
                                    onNavigateToViewer(media.contentId)
                                }
                            }
                        }
                        
                        Box(Modifier.fillMaxWidth()) {
                            if (media.contentId in unavailableIds) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(ExpressiveShapes.LargeIncreased)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                                    val pending = media.contentId in movingIds
                                    Icon(if (pending) Icons.Outlined.HourglassEmpty else Icons.Outlined.CheckCircle,
                                        stringResource(if (pending) R.string.qs_pending else R.string.qs_processed),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else PhotoTile(
                                media = media,
                                isSelected = isSelected,
                                isSelectionMode = isSelectionMode,
                                isFastScrolling = isFastScrolling || isScrollbarDragging,
                                onClick = onPhotoClick,
                                onLongClick = null,
                            )
                            if (isReserved && media.contentId !in unavailableIds) {
                                Box(
                                    Modifier.matchParentSize().clip(ExpressiveShapes.LargeIncreased)
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = .55f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Outlined.HourglassEmpty, stringResource(R.string.qs_pending),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (displayedItems.isEmpty() && emptyMessage != null) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (!quickSortBusy) com.pixel.gallery.ui.components.GalleryScrollbar(
            lazyGridState = state,
            layoutModifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    top = if (quickSort?.dockTop == true) dockHeight + 16.dp else 0.dp,
                    bottom = effectiveScrollbarBottomPadding + if (quickSort != null && !quickSort.dockTop) dockHeight + 24.dp else 0.dp,
                ),
            positionLabelProvider = scrollbarPositionLabelProvider,
            onDragStateChanged = { isScrollbarDragging = it }
        )

        if (quickSort != null) {
            QuickSortDock(
                config = quickSort.copy(reservedIds = reservedIds),
                gestures = quickSortGestures,
                selectedIds = selectedIds,
                modifier = Modifier.align(if (quickSort.dockTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .fillMaxWidth()
                    // Translate the intact dock as the chooser rises. A growing bottom
                    // padding would constrain its measurement and squash the album rows.
                    .offset(y = if (quickSort.dockTop) 0.dp else -effectiveBottomPadding)
                    .padding(top = if (quickSort.dockTop) 8.dp else 0.dp,
                        bottom = if (quickSort.dockTop) 0.dp else 16.dp),
                onMeasuredHeight = { dockHeightPx = it },
            )
            QuickSortPhotoDragPreview(quickSortGestures)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PhotoTile(
    media: MediaEntry,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isFastScrolling: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val thumbnailAnchor = Modifier.viewerThumbnailAnchor(media.viewerTransitionKey(), ExpressiveShapes.GridCornerRadius)
    val thumbnailListener = com.pixel.gallery.ui.viewer.rememberViewerThumbnailListener(media.viewerTransitionKey())
    val transitionRegistry = com.pixel.gallery.ui.viewer.LocalViewerTransitions.current
    val open = {
        if (!isSelectionMode) transitionRegistry?.captureOpening(media.viewerTransitionKey())
        onClick()
    }
    val isVideo = remember(media.sourceMimeType) { media.sourceMimeType.startsWith("video/") }
    val context = LocalContext.current
    val model = remember(media.uri, media.sourceMimeType, media.sizeBytes,
        media.sourceRotationDegrees, media.dateModifiedMillis, isFastScrolling) {
        if (isFastScrolling) null
        else AvesAppGlideModule.getModel(
            context = context,
            uri = Uri.parse(media.uri),
            mimeType = media.sourceMimeType,
            pageId = null,
            sizeBytes = media.sizeBytes,
            isThumbnail = true,
            rotationDegrees = media.sourceRotationDegrees,
            dateModifiedMillis = media.dateModifiedMillis
        )
    }
    val signatureKey = remember(media.dateModifiedMillis) {
        ObjectKey(media.dateModifiedMillis)
    }
    val transform = remember(signatureKey, thumbnailListener) {
        { requestBuilder: com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> ->
            requestBuilder
                // Keep the cached 200 px resource untransformed. Compose still
                // draws it with ContentScale.Crop, while the viewer can draw the
                // same cached pixels with ContentScale.Fit.
                .dontTransform()
                .format(DecodeFormat.PREFER_RGB_565)
                .diskCacheStrategy(com.pixel.gallery.glide.DiagnosticCachePolicy.disk(DiskCacheStrategy.RESOURCE))
                .signature(signatureKey)
                .override(200)
                .addListener(thumbnailListener)
        }
    }
    val indexedDuration = media.durationMillis?.takeIf { it > 0 }
    val duration by androidx.compose.runtime.produceState(
        indexedDuration, media, isFastScrolling,
    ) {
        value = indexedDuration
        if (isVideo && indexedDuration == null && !isFastScrolling) {
            value = com.pixel.gallery.glide.SoftwareVideoPreview.duration(
                context, Uri.parse(media.uri), media.dateModifiedMillis, media.sizeBytes,
            )
        }
    }
    val formattedDuration = remember(duration) {
        duration?.let { ms ->
            val totalSeconds = ms / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            val hours = minutes / 60
            if (hours > 0) {
                java.lang.String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", hours, minutes % 60, seconds)
            } else {
                java.lang.String.format(java.util.Locale.getDefault(), "%d:%02d", minutes, seconds)
            }
        }
    }

    // Keep one thumbnail composition through selection and use animated values
    // only from the first selection until the deselection animation settles.
    val selectionState = remember(media.contentId) { MutableTransitionState(isSelected) }
    if (selectionState.targetState != isSelected) {
        SideEffect { selectionState.targetState = isSelected }
    }
    val transition = if (isSelected || selectionState.currentState || selectionState.targetState || !selectionState.isIdle) {
        rememberTransition(selectionState, label = "SelectionTransition")
    } else null
    val scale = transition?.animateFloat(
        label = "Scale",
        transitionSpec = {
            if (targetState) {
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)
            } else {
                spring(stiffness = Spring.StiffnessLow)
            }
        }
    ) { state ->
        if (state) 0.92f else 1.0f
    }
    val cornerRadius = transition?.animateDp(
        label = "CornerRadius",
        transitionSpec = { spring(stiffness = Spring.StiffnessLow) }
    ) { state ->
        if (state) 28.dp else ExpressiveShapes.GridCornerRadius
    }
    val overlayAlpha = transition?.animateFloat(
        label = "OverlayAlpha",
        transitionSpec = { tween(200) }
    ) { state ->
        if (state) 0.3f else 0.0f
    }

    PhotoTileContent(
        modifier = thumbnailAnchor,
        model = model,
        isVideo = isVideo,
        formattedDuration = formattedDuration,
        scale = scale,
        cornerRadius = cornerRadius,
        overlayAlpha = overlayAlpha,
        isSelected = isSelected,
        isSelectionMode = isSelectionMode,
        transform = transform,
        onClick = open,
        onLongClick = onLongClick
    )
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun PhotoTileContent(
    model: Any?,
    isVideo: Boolean,
    formattedDuration: String?,
    scale: State<Float>?,
    cornerRadius: State<Dp>?,
    overlayAlpha: State<Float>?,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    transform: (com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable>) -> com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable>,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val restoredRequest = com.pixel.gallery.ui.viewer.rememberRestoredThumbnailRequest(model, transform)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale?.value ?: 1f
                scaleY = scaleX
                clip = true
                shape = RoundedCornerShape(cornerRadius?.value ?: ExpressiveShapes.GridCornerRadius)
            }
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        GlideImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(restoredRequest.modifier),
            requestBuilderTransform = restoredRequest.transform
        )
        
        // Selection overlay
        if (overlayAlpha != null) {
            val overlayColor = MaterialTheme.colorScheme.primary
            Box(Modifier.matchParentSize().drawBehind {
                val alpha = overlayAlpha.value
                if (alpha > 0f) drawRect(overlayColor.copy(alpha = alpha))
            })
        }
        
        // Selection indicators
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSelected,
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut()
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp).background(Color.White, CircleShape)
                    )
                }
                
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isSelected,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(Color.Black.copy(alpha = 0.3f), CircleShape)
                            .padding(2.dp)
                            .background(Color.White.copy(alpha = 0.5f), CircleShape)
                    )
                }
            }
        }
        
        // Video indicators
        if (isVideo) {
            Row(
                modifier = Modifier
                    .align(if (isSelectionMode) Alignment.TopStart else Alignment.TopEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (formattedDuration != null) {
                    Text(
                        text = formattedDuration,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
fun AlbumsScreen(
    albums: List<Album>,
    bottomPadding: Dp = 0.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    onNavigateToFavourites: () -> Unit,
    onNavigateToTrash: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onExclude: (String) -> Unit = {},
    onHide: (String) -> Unit = {},
    onRename: suspend (String, String) -> Result<Unit>,
    selectedPaths: Set<String> = emptySet(),
    selectionMode: Boolean = false,
    onToggleAlbumSelection: (String) -> Unit = {},
    columns: Int = 4,
    onColumnsChange: (Int) -> Unit = {},
    showHeaderButtons: Boolean = true,
    emptyMessage: String? = null,
) {
    val entries = remember(albums) {
        albums.map { album ->
            AlbumCollectionItem(
                key = album.path,
                title = album.name,
                subtitle = "${album.itemCount} items",
                coverUri = album.coverUri.takeIf { it.isNotBlank() },
                coverModifiedMillis = album.lastModified,
            )
        }
    }
    AlbumCollectionGrid.instance.Content(
        entries = entries,
        columns = columns,
        onColumnsChange = onColumnsChange,
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        bottomPadding = bottomPadding,
        emptyMessage = emptyMessage,
        selectedKeys = selectedPaths,
        selectionMode = selectionMode,
        onOpen = onNavigateToAlbum,
        onToggleSelection = onToggleAlbumSelection,
        beforeItems = {
            if (showHeaderButtons) {
                // Reuse the existing Favourites slot for Labels; keep the Bin slot unchanged.
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AlbumHeaderButton(
                            modifier = Modifier.weight(1.0f),
                            icon = Icons.Outlined.Label,
                            label = stringResource(R.string.qs_labels_title),
                            onClick = onNavigateToFavourites
                        )
                        AlbumHeaderButton(
                            modifier = Modifier.weight(1.0f),
                            icon = Icons.Outlined.DeleteOutline,
                            label = "Recycle Bin",
                            onClick = onNavigateToTrash
                        )
                    }
                }
            }
        },
    )
}

/** Shared album/label presentation. Filesystem actions belong to the caller. */
@OptIn(ExperimentalGlideComposeApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AlbumCoverCard(
    title: String,
    subtitle: String,
    coverUri: String?,
    coverModifiedMillis: Long,
    onClick: () -> Unit,
    columns: Int = 4,
    enabled: Boolean = true,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    coverMimeType: String? = null,
    coverSizeBytes: Long? = null,
    coverRotationDegrees: Int = 0,
    emptyIcon: ImageVector = Icons.Outlined.Folder,
    coverInset: androidx.compose.ui.unit.Dp = 0.dp,
    coverShape: androidx.compose.ui.graphics.Shape = ExpressiveShapes.ExtraLargeIncreased,
    titleMaxLines: Int = Int.MAX_VALUE,
    coverContent: (@Composable BoxScope.() -> Unit)? = null,
    coverBackground: Color? = null,
    coverBorder: BorderStroke? = null,
    coverBadge: (@Composable BoxScope.() -> Unit)? = null,
    onClickLabel: String? = null,
    onDoubleClick: (() -> Unit)? = null,
    showCaption: Boolean = true,
    captionContent: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val mimeType = remember(coverUri, coverMimeType) {
        coverMimeType ?: run {
            val extension = MimeTypeMap.getFileExtensionFromUrl(coverUri.orEmpty())
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "image/jpeg"
        }
    }
    val model = remember(coverUri, mimeType, coverModifiedMillis, coverSizeBytes, coverRotationDegrees) {
        coverUri?.let { AvesAppGlideModule.getModel(
            context = context,
            uri = Uri.parse(it),
            mimeType = mimeType,
            pageId = null,
            sizeBytes = coverSizeBytes,
            isThumbnail = true,
            rotationDegrees = coverRotationDegrees,
            dateModifiedMillis = coverModifiedMillis
        ) }
    }
    val signatureKey = remember(coverModifiedMillis) {
        ObjectKey(coverModifiedMillis)
    }
    val transform = remember(signatureKey) {
        { requestBuilder: com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> ->
            requestBuilder
                .format(DecodeFormat.PREFER_RGB_565)
                .diskCacheStrategy(com.pixel.gallery.glide.DiagnosticCachePolicy.disk(DiskCacheStrategy.RESOURCE))
                .signature(signatureKey)
                .override(200)
                .thumbnail(requestBuilder.clone().sizeMultiplier(0.1f))
        }
    }

    val titleStyle = when {
        columns <= 4 -> EmphasizedTypography.LabelLarge
        columns == 5 -> EmphasizedTypography.LabelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp)
        else -> EmphasizedTypography.LabelLarge.copy(fontSize = 11.sp, lineHeight = 14.sp)
    }
    val subtitleStyle = if (columns <= 4) MaterialTheme.typography.labelSmall
        else MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp)

    val spacerHeight = when (columns) {
        1, 2 -> 12.dp
        3 -> 8.dp
        else -> 6.dp
    }
    val showFullAlbumNames = LocalShowFullAlbumNames.current
    val visibleTitleLines = if (showFullAlbumNames) titleMaxLines else minOf(titleMaxLines, 2)
    val subtitleTopPadding = if (columns <= 2) 2.dp else 0.dp
    val textMeasurer = rememberTextMeasurer()
    val captionMinHeight = if (showFullAlbumNames) 0.dp else {
        // Reserve space below short captions so the next row starts at the same height.
        val titleHeight = textMeasurer.measure(
            text = List(visibleTitleLines) { "Ag" }.joinToString("\n"),
            style = LocalTextStyle.current.merge(titleStyle),
        ).size.height
        val subtitleHeight = textMeasurer.measure(
            text = "Ag",
            style = LocalTextStyle.current.merge(subtitleStyle),
        ).size.height
        with(LocalDensity.current) { (titleHeight + subtitleHeight).toDp() } + subtitleTopPadding
    }
    val selectionTransition = updateTransition(selected, label = "AlbumSelectionTransition")
    val coverScale by selectionTransition.animateFloat(
        label = "AlbumCoverSelectionScale",
        transitionSpec = {
            if (targetState) spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)
            else spring(stiffness = Spring.StiffnessLow)
        },
    ) { if (it) 0.92f else 1f }
    val coverRadius by selectionTransition.animateDp(
        label = "AlbumCoverSelectionCornerRadius",
        transitionSpec = { spring(stiffness = Spring.StiffnessLow) },
    ) { if (it) 28.dp else 32.dp }
    val selectedOverlayAlpha by selectionTransition.animateFloat(
        label = "AlbumCoverSelectionOverlay",
        transitionSpec = { tween(200) },
    ) { if (it) 0.3f else 0f }
    val animatedCoverShape = if (selectionMode || selected) RoundedCornerShape(coverRadius) else coverShape

    Column(
        modifier = Modifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = enabled,
            onClick = onClick,
            onClickLabel = onClickLabel,
            onDoubleClick = onDoubleClick,
            onLongClick = onLongClick
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(coverInset)
                .graphicsLayer {
                    scaleX = coverScale
                    scaleY = coverScale
                    clip = true
                    shape = animatedCoverShape
                }
                .background(
                    color = coverBackground ?: MaterialTheme.colorScheme.surfaceVariant,
                    shape = animatedCoverShape
                )
                .clip(animatedCoverShape)
                .then(if (coverBorder != null) Modifier.border(coverBorder, animatedCoverShape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            if (coverContent != null) {
                coverContent()
            } else if (coverUri != null) {
                val restoredRequest = com.pixel.gallery.ui.viewer.rememberRestoredThumbnailRequest(model, transform)
                GlideImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(restoredRequest.modifier),
                    requestBuilderTransform = restoredRequest.transform
                )
            } else {
                Icon(
                    imageVector = emptyIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(when (columns) { 1, 2 -> 56.dp; 3 -> 36.dp; 4 -> 28.dp; else -> 20.dp })
                )
            }
            if (selectedOverlayAlpha > 0f) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = selectedOverlayAlpha)))
            }
            if (selectionMode) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(2.dp),
                        )
                    }
                }
                if (!selected) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp)
                            .background(Color.Black.copy(alpha = 0.3f), CircleShape)
                            .padding(2.dp)
                            .background(Color.White.copy(alpha = 0.55f), CircleShape)
                    )
                }
            } else if (selected) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(2.dp),
                    )
                }
            }
            coverBadge?.invoke(this)
        }
        if (showCaption) Spacer(Modifier.height(spacerHeight))
        if (showCaption) Column(modifier = Modifier.fillMaxWidth().heightIn(min = captionMinHeight)) {
            Text(
                text = title,
                style = titleStyle,
                maxLines = visibleTitleLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp)
            )
            Text(
                text = subtitle,
                style = subtitleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = subtitleTopPadding)
            )
        }

        captionContent()
    }
}

@Composable
fun PhotoTilePlaceholder(index: Int) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(ExpressiveShapes.LargeIncreased)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AlbumHeaderButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = ExpressiveShapes.LargeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Row(
            modifier = Modifier
                .padding(vertical = 16.dp, horizontal = 12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = EmphasizedTypography.LabelLarge
            )
        }
    }
}

@Composable
fun DateHeader(
    title: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelection: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(start = 8.dp, top = 16.dp, bottom = 8.dp, end = 16.dp)
            .fillMaxWidth()
            .clickable(enabled = isSelectionMode, onClick = onToggleSelection),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = EmphasizedTypography.LabelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        // Keep the header's measured height stable when selection mode changes.
        Box(modifier = Modifier.size(24.dp)) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = "Select Group",
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
