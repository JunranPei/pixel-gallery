package com.pixel.gallery.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.pixel.gallery.R

@Composable
internal fun albumSelectionBar(
    count: Int,
    onClear: () -> Unit,
    collectionTitle: String? = null,
    groupExpanded: Boolean = false,
    onToggleGroup: (() -> Unit)? = null,
    enabled: Boolean = true,
    renameDescription: String = stringResource(R.string.album_rename),
    onRename: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    onUnhide: (() -> Unit)? = null,
    onExclude: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    canFindDuplicates: Boolean = true,
    findDuplicatesLabel: String = stringResource(R.string.duplicate_find_selected_albums),
    extraMenu: @Composable (close: () -> Unit) -> Unit = {},
    onFindDuplicates: (() -> Unit)? = null,
    onAddToGroup: (() -> Unit)? = null,
    onPin: (() -> Unit)? = null,
    pinned: Boolean = false,
    onSort: (() -> Unit)? = null,
): GallerySelectionBar {
    var showMenu by remember(collectionTitle) { mutableStateOf(false) }
    val actions = listOfNotNull(
        onPin?.let {
            galleryDockAction(
                if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                stringResource(if (pinned) R.string.gallery_dock_unpin else R.string.gallery_dock_pin),
                enabled = enabled, checked = pinned, onClick = it,
            )
        },
        onRename?.takeIf { count == 1 }?.let {
            galleryDockAction(Icons.Outlined.Edit, renameDescription,
                stringResource(R.string.settings), enabled = enabled, onClick = it)
        },
        onToggleGroup?.let {
            galleryDockAction(
                if (groupExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                stringResource(if (groupExpanded) R.string.album_group_collapse else R.string.album_group_expand, collectionTitle.orEmpty()),
                stringResource(if (groupExpanded) R.string.gallery_dock_collapse else R.string.gallery_dock_expand),
                enabled = enabled, onClick = it,
            )
        },
        onHide?.let {
            galleryDockAction(Icons.Outlined.VisibilityOff, stringResource(R.string.hide_album),
                stringResource(R.string.gallery_dock_hide), enabled = enabled, onClick = it)
        },
        onUnhide?.let {
            galleryDockAction(Icons.Outlined.Visibility, stringResource(R.string.unhide), enabled = enabled, onClick = it)
        },
        onDelete?.let {
            galleryDockAction(Icons.Outlined.Delete, stringResource(R.string.delete), enabled = enabled, onClick = it)
        },
    )
    val overflow: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? =
        if (onFindDuplicates != null || onAddToGroup != null || onSort != null || onExclude != null) {
            {
                onAddToGroup?.let { action ->
                    GalleryMenuRow(stringResource(R.string.album_group_add), Icons.Outlined.Folder, enabled = enabled) {
                        showMenu = false
                        action()
                    }
                }
                onSort?.let { action ->
                    GalleryMenuRow(stringResource(R.string.gallery_dock_sort_group), Icons.AutoMirrored.Filled.Sort, enabled = enabled) {
                        showMenu = false
                        action()
                    }
                }
                onExclude?.let { action ->
                    GalleryMenuRow(stringResource(R.string.exclude_album), Icons.Outlined.FolderOff, enabled = enabled) {
                        showMenu = false
                        action()
                    }
                }
                extraMenu { showMenu = false }
                onFindDuplicates?.let { action ->
                    GalleryMenuRow(findDuplicatesLabel, Icons.Outlined.FileCopy,
                        accented = true, enabled = enabled && canFindDuplicates) {
                        showMenu = false
                        action()
                    }
                }
            }
        } else null
    return GallerySelectionBar(count, onClear, actions, showMenu, { showMenu = it }, overflow)
}
