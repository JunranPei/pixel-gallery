package com.pixel.gallery.ui.labels

import com.pixel.gallery.ui.GalleryPage
import com.pixel.gallery.ui.GalleryPageContent
import com.pixel.gallery.ui.GalleryHeader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.LabelOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.pixel.gallery.R
import com.pixel.gallery.data.local.entity.LabelEntry
import com.pixel.gallery.ui.home.PhotosScreen
import com.pixel.gallery.ui.quicksort.QuickSortUiConfig
import com.pixel.gallery.ui.theme.EmphasizedTypography
import com.pixel.gallery.ui.gallery.rememberAlbumSearch
import com.pixel.gallery.ui.viewmodel.PhotosViewModel.GridItem
import com.pixel.gallery.ui.components.GalleryOverflowButton
import com.pixel.gallery.ui.components.GalleryMenuRow
import com.pixel.gallery.ui.components.GalleryMediaFilter
import com.pixel.gallery.ui.components.MediaTypeMenuSection
import com.pixel.gallery.model.MediaTypeFilter
import com.pixel.gallery.ui.gallery.filterAlbumGridItems
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelPhotosScreen(
    label: LabelEntry?, items: List<GridItem>?, selectedIds: Set<Long>, columns: Int,
    gridState: LazyGridState, onBack: () -> Unit, onNavigateToViewer: (Long, MediaTypeFilter, String) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit, onToggleSelection: (Long) -> Unit,
    onColumnsChange: (Int) -> Unit, quickSort: QuickSortUiConfig?,
    onToggleQuickSort: () -> Unit,
    onSortPhotos: () -> Unit = {},
    onRemoveFromLabel: (Set<Long>) -> Unit = {},
    onEditLabel: () -> Unit = {},
    onSetCover: () -> Unit = {},
    isForeground: Boolean = true,
    selectionMode: Boolean = selectedIds.isNotEmpty(),
    bottomPadding: Dp = 0.dp,
): GalleryPageContent {
    var showMenu by remember { mutableStateOf(false) }
    var searchMode by rememberSaveable(label?.id) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(label?.id) { mutableStateOf("") }
    var searchFocusRequested by remember(label?.id) { mutableStateOf(false) }
    var mediaType by rememberSaveable(label?.id) { mutableStateOf(MediaTypeFilter.ALL) }
    val scope = rememberCoroutineScope()
    val selectMediaType: (MediaTypeFilter) -> Unit = { type ->
        if (type != mediaType) {
            mediaType = type
            onSelectionChange(emptySet())
            scope.launch { gridState.scrollToItem(0) }
        }
    }
    val displayedItems = remember(items, searchQuery, mediaType) {
        filterAlbumGridItems(items.orEmpty(), searchQuery, mediaType)
    }
    return GalleryPage(mediaFilter = GalleryMediaFilter(mediaType, selectMediaType), topBar = {
        GalleryHeader(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            search = rememberAlbumSearch(
                isSearchMode = searchMode,
                onSearchModeChange = { enabled ->
                    if (enabled && !searchMode) searchFocusRequested = true
                    if (!enabled) searchFocusRequested = false
                    searchMode = enabled
                },
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                searchPlaceholder = stringResource(R.string.album_search_files),
                clearSearchDescription = stringResource(R.string.album_clear_search),
                focusRequested = searchFocusRequested,
                onFocusRequestConsumed = { searchFocusRequested = false },
                backEnabled = isForeground,
            ),
            title = {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            label?.let { labelDisplayName(it) } ?: stringResource(R.string.labels_title),
                            style = EmphasizedTypography.TitleLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        val count = displayedItems.count { it is GridItem.Photo }
                        if (items != null) Text(
                            androidx.compose.ui.res.pluralStringResource(
                                when (mediaType) {
                                    MediaTypeFilter.ALL -> R.plurals.media_type_item_count
                                    MediaTypeFilter.IMAGES -> R.plurals.media_type_image_count
                                    MediaTypeFilter.VIDEOS -> R.plurals.media_type_video_count
                                }, count, count,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.labels_back)) } },
            actions = {
                    GalleryOverflowButton(expanded = showMenu, onExpandedChange = { showMenu = it }) {
                        GalleryMenuRow(stringResource(R.string.collection_settings), Icons.Outlined.Edit,
                            onClick = { showMenu = false; onSetCover() })
                        if (quickSort != null) MediaTypeMenuSection(mediaType) { type ->
                            showMenu = false
                            selectMediaType(type)
                        }
                        GalleryMenuRow("Sort Photos", Icons.Default.Sort, accented = true, onClick = { showMenu = false; onSortPhotos() })
                        GalleryMenuRow("Edit label", Icons.Outlined.Label, accented = true, onClick = { showMenu = false; onEditLabel() })
                        if (selectedIds.isNotEmpty()) GalleryMenuRow(
                            "Remove selected from label", Icons.Outlined.LabelOff, accented = true,
                            onClick = { showMenu = false; onRemoveFromLabel(selectedIds) },
                        )
                        if (quickSort == null) GalleryMenuRow(
                            label = stringResource(R.string.qs_start),
                            icon = Icons.Outlined.DriveFileMove,
                            accented = true,
                            onClick = { showMenu = false; onToggleQuickSort() },
                        )
                    }
            })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            PhotosScreen(items = displayedItems, gridContextKey = searchQuery to mediaType,
                onNavigateToViewer = { onNavigateToViewer(it, mediaType, searchQuery.trim()) },
                selectedIds = selectedIds, selectionMode = selectionMode,
                onSelectionChange = onSelectionChange, onToggleSelection = onToggleSelection,
                columns = columns, onColumnsChange = onColumnsChange, state = gridState,
                bottomPadding = if (quickSort != null) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else bottomPadding,
                emptyMessage = when {
                    items == null -> null
                    searchQuery.isNotBlank() -> "No matching files"
                    items.isEmpty() -> stringResource(R.string.labels_empty_contents)
                    mediaType == MediaTypeFilter.IMAGES -> stringResource(R.string.media_type_no_images)
                    mediaType == MediaTypeFilter.VIDEOS -> stringResource(R.string.media_type_no_videos)
                    else -> stringResource(R.string.labels_empty_contents)
                }, quickSort = quickSort)
        }
    }
}
