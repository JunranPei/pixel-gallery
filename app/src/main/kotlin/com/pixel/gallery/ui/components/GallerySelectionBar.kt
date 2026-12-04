package com.pixel.gallery.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pixel.gallery.R
import com.pixel.gallery.ui.GalleryHeader
import com.pixel.gallery.ui.GalleryHeaderSpec

internal class GalleryDockAction(
    val label: String,
    val shortLabel: String = label,
    val enabled: Boolean = true,
    val showProgress: Boolean = false,
    val checked: Boolean = false,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit,
)

internal fun galleryDockAction(
    icon: ImageVector,
    label: String,
    shortLabel: String = label,
    enabled: Boolean = true,
    showProgress: Boolean = false,
    checked: Boolean = false,
    onClick: () -> Unit,
) = GalleryDockAction(label, shortLabel, enabled, showProgress, checked, { Icon(icon, null) }, onClick)

internal class GallerySelectionBar(
    val count: Int,
    val onClear: () -> Unit,
    val actions: List<GalleryDockAction>,
    private val overflowExpanded: Boolean,
    private val onOverflowChange: (Boolean) -> Unit,
    private val overflow: (@Composable ColumnScope.() -> Unit)?,
) {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun header(showActions: Boolean): GalleryHeaderSpec = GalleryHeader(
        title = { SelectedCountBadge(count) },
        navigationIcon = {
            IconButton(onClick = onClear) {
                Icon(Icons.Default.Close, stringResource(R.string.clear_selection))
            }
        },
        actions = {
            Row(
                horizontalArrangement = Arrangement.spacedBy((-8).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showActions) actions.forEach { action ->
                    IconButton(
                        enabled = action.enabled && !action.showProgress,
                        onClick = action.onClick,
                        modifier = Modifier.semantics { contentDescription = action.label },
                    ) {
                        if (action.showProgress) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else action.icon()
                    }
                }
                if (overflow != null) GalleryOverflowButton(
                    expanded = overflowExpanded,
                    onExpandedChange = onOverflowChange,
                    content = overflow,
                )
            }
        },
    )
}
