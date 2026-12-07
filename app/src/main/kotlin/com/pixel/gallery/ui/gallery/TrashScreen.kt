package com.pixel.gallery.ui.gallery

import com.pixel.gallery.ui.GalleryPage
import com.pixel.gallery.ui.GalleryPageContent
import com.pixel.gallery.ui.GalleryHeader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.hilt.navigation.compose.hiltViewModel
import com.pixel.gallery.ui.home.PhotosScreen
import com.pixel.gallery.ui.theme.EmphasizedTypography
import com.pixel.gallery.ui.viewmodel.PhotosViewModel
import com.pixel.gallery.ui.viewmodel.PhotosViewModel.GridItem
import com.pixel.gallery.ui.components.MediaCollectionTopBar
import com.pixel.gallery.model.MediaTypeFilter
import com.pixel.gallery.ui.components.GalleryMediaFilter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    onBack: () -> Unit,
    onNavigateToViewer: (Long, MediaTypeFilter) -> Unit,
    onSort: () -> Unit = {},
    selectedIds: Set<Long> = emptySet(),
    onSelectionChange: (Set<Long>) -> Unit = {},
    onToggleSelection: (Long) -> Unit = {},
    items: List<GridItem> = emptyList(),
    gridState: LazyGridState = rememberLazyGridState(),
    bottomPadding: Dp = 0.dp,
    viewModel: PhotosViewModel = hiltViewModel()
): GalleryPageContent {
    val gridColumns by viewModel.trashGridColumns.collectAsState()
    var mediaType by rememberSaveable { mutableStateOf(MediaTypeFilter.ALL) }
    val scope = rememberCoroutineScope()
    val displayedItems = remember(items, mediaType) { filterAlbumGridItems(items, "", mediaType) }
    LaunchedEffect(items.isEmpty()) {
        if (items.isEmpty()) gridState.scrollToItem(0)
    }

    return GalleryPage(
        mediaFilter = GalleryMediaFilter(mediaType) { type ->
            mediaType = type
            onSelectionChange(emptySet())
            scope.launch { gridState.scrollToItem(0) }
        },
        topBar = {

                MediaCollectionTopBar("Recycle Bin", onBack, sortLabel = "Sort Bin", onSort = onSort)

        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                ,
        ) {
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "Bin is Empty",
                    style = EmphasizedTypography.HeadlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Items in the bin will be permanently deleted after 30 days.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                PhotosScreen(
                    items = displayedItems,
                    gridContextKey = mediaType,
                    onNavigateToViewer = { onNavigateToViewer(it, mediaType) },
                    selectedIds = selectedIds,
                    onSelectionChange = onSelectionChange,
                    onToggleSelection = onToggleSelection,
                    columns = gridColumns,
                    onColumnsChange = { viewModel.setPageGridColumns("trash", it) },
                    state = gridState,
                    bottomPadding = bottomPadding,
                    emptyMessage = emptyMediaTypeMessage(mediaType),
                )
            }
        }
        }
    }
}
