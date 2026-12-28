package io.github.andrearandazzo.papyrus.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.data.Folder
import io.github.andrearandazzo.papyrus.data.LibraryView
import io.github.andrearandazzo.papyrus.ui.components.CategoryStyle
import io.github.andrearandazzo.papyrus.ui.components.SectionLabel
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon
import io.github.andrearandazzo.papyrus.ui.components.categoryStyle

/** List / Grid / Folders as one small segmented control; the chosen one is filled, on mint. */
@Composable
fun LibraryViewSwitch(selected: LibraryView, onSelect: (LibraryView) -> Unit) {
    Row(
        Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .padding(3.dp)
            .selectableGroup(),
    ) {
        LibraryView.entries.forEach { view ->
            val isSelected = view == selected
            val (icon, selectedIcon, label) = when (view) {
                LibraryView.LIST -> Triple(R.drawable.ic_view_agenda, R.drawable.ic_view_agenda_filled, R.string.list_view)
                LibraryView.GRID -> Triple(R.drawable.ic_grid_view, R.drawable.ic_grid_view_filled, R.string.grid_view)
                LibraryView.FOLDERS -> Triple(R.drawable.ic_folder, R.drawable.ic_folder_filled, R.string.folders_view)
            }
            val description = stringResource(label)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 44.dp, height = 40.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(view) }
                    .semantics { contentDescription = description },
            ) {
                SymbolIcon(if (isSelected) selectedIcon else icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * The Folders overview, like apps on a home screen: four per row on a phone, "No category" last.
 * With larger text there are fewer per row, so names keep whole words.
 */
@Composable
fun FolderGrid(folders: List<Folder>, onOpen: (Folder) -> Unit) {
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 80.dp * textScale),
        // Bottom padding keeps the last folders clear of the "+" button.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 2.dp)) {
                SectionLabel(stringResource(R.string.nav_categories), Modifier.weight(1f))
                Text(
                    pluralStringResource(R.plurals.folder_count, folders.size, folders.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(folders, key = { it.filterId }) { folder -> FolderIcon(folder, onClick = { onOpen(folder) }) }
    }
}

/** A folder as an app icon: tinted tile, name and document count. All of it can be tapped. */
@Composable
private fun FolderIcon(folder: Folder, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
    ) {
        Box {
            CategoryTile(folder.style(), size = 60, shape = MaterialTheme.shapes.medium)
            if (folder.urgentCount > 0) {
                UrgentBadge(folder.urgentCount, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            folder.name(),
            // Only a single word wider than the folder is ever split, with a hyphen.
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp, hyphens = Hyphens.Auto),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            pluralStringResource(R.plurals.category_document_count, folder.documentCount, folder.documentCount),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Like an app's notification badge: how many documents are expired or expire soon. */
@Composable
private fun UrgentBadge(count: Int, modifier: Modifier = Modifier) {
    val description = pluralStringResource(R.plurals.folder_urgent, count, count)
    Text(
        if (count > 99) "99+" else count.toString(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
        color = MaterialTheme.colorScheme.onError,
        textAlign = TextAlign.Center,
        modifier = modifier
            // A ring in the page's color separates it from the tile.
            .background(MaterialTheme.colorScheme.surface, CircleShape)
            .padding(2.dp)
            .background(MaterialTheme.colorScheme.error, CircleShape)
            .widthIn(min = 20.dp)
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .semantics { contentDescription = description },
    )
}

/** Top bar inside a folder: back, the category's icon and name, and how many documents it holds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderTopBar(folder: Folder, onBack: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) {
                SymbolIcon(R.drawable.ic_arrow_back, contentDescription = stringResource(R.string.back))
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryTile(folder.style(), size = 40)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        folder.name(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pluralStringResource(R.plurals.category_document_count, folder.documentCount, folder.documentCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun CategoryTile(style: CategoryStyle, size: Int, shape: Shape = MaterialTheme.shapes.small) {
    Box(
        Modifier
            .size(size.dp)
            .background(style.tint.copy(alpha = 0.3f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(style.icon), contentDescription = null, modifier = Modifier.size((size / 2).dp))
    }
}

@Composable
private fun Folder.name(): String = category?.name ?: stringResource(R.string.no_category)

private fun Folder.style(): CategoryStyle =
    category?.let(::categoryStyle) ?: CategoryStyle(R.drawable.ic_cat_tray, NO_CATEGORY_TINT)

/** Neutral grey: "No category" isn't a category of its own. */
private val NO_CATEGORY_TINT = Color(0xFF9A9C94)
