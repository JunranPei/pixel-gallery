package com.pixel.gallery.ui.gallery

import com.pixel.gallery.ui.GalleryPage
import com.pixel.gallery.ui.GalleryPageContent
import com.pixel.gallery.ui.GalleryHeader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveable
import com.pixel.gallery.ui.theme.EmphasizedTypography
import androidx.hilt.navigation.compose.hiltViewModel
import com.pixel.gallery.ui.home.PhotosScreen
import com.pixel.gallery.ui.viewmodel.PhotosViewModel
import com.pixel.gallery.ui.viewmodel.PhotosViewModel.GridItem
import com.pixel.gallery.model.MediaTypeFilter
import com.pixel.gallery.ui.components.GalleryMediaFilter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavouritesScreen(
    onBack: () -> Unit,
    onNavigateToViewer: (Long, MediaTypeFilter) -> Unit,
    selectedIds: Set<Long> = emptySet(),
    onSelectionChange: (Set<Long>) -> Unit = {},
    onToggleSelection: (Long) -> Unit = {},
    items: List<GridItem> = emptyList(),
    gridState: LazyGridState = rememberLazyGridState(),
    bottomPadding: Dp = 0.dp,
    viewModel: PhotosViewModel = hiltViewModel()
): GalleryPageContent {
    val gridColumns by viewModel.favouritesGridColumns.collectAsState()
    var mediaType by rememberSaveable { mutableStateOf(MediaTypeFilter.ALL) }
    val scope = rememberCoroutineScope()
    val displayedItems = remember(items, mediaType) { filterAlbumGridItems(items, "", mediaType) }

    return GalleryPage(
        mediaFilter = GalleryMediaFilter(mediaType) { type ->
            mediaType = type
            onSelectionChange(emptySet())
            scope.launch { gridState.scrollToItem(0) }
        },
        topBar = {

                GalleryHeader(
                    title = { 
                        Text(
                            "Favourites",
                            style = EmphasizedTypography.TitleLarge
                        ) 
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )

        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.StarOutline,
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "No Favourites Yet",
                    style = EmphasizedTypography.HeadlineMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Box(modifier = Modifier.padding(innerPadding)) {
                PhotosScreen(
                    items = displayedItems,
                    gridContextKey = mediaType,
                    onNavigateToViewer = { onNavigateToViewer(it, mediaType) },
                    selectedIds = selectedIds,
                    onSelectionChange = onSelectionChange,
                    onToggleSelection = onToggleSelection,
                    columns = gridColumns,
                    onColumnsChange = { viewModel.setPageGridColumns("favourites", it) },
                    state = gridState,
                    bottomPadding = bottomPadding,
                    emptyMessage = emptyMediaTypeMessage(mediaType),
                )
            }
        }
    }
}
