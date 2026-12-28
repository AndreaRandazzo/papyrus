package io.github.andrearandazzo.papyrus.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.Folder
import io.github.andrearandazzo.papyrus.data.LibraryView
import io.github.andrearandazzo.papyrus.ui.components.CategoryStyle
import io.github.andrearandazzo.papyrus.ui.components.CategoryTile
import io.github.andrearandazzo.papyrus.ui.components.DropdownMenu
import io.github.andrearandazzo.papyrus.ui.components.NO_CATEGORY_STYLE
import io.github.andrearandazzo.papyrus.ui.components.SectionLabel
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon
import io.github.andrearandazzo.papyrus.ui.components.UrgentBadge
import io.github.andrearandazzo.papyrus.ui.components.styleOf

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
fun FolderGrid(folders: List<Folder>, tree: CategoryTree, onOpen: (Folder) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = folderWidth()),
        // Bottom padding keeps the last folders clear of the "+" button.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(FOLDER_GAP),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SectionRow(
                stringResource(R.string.nav_categories),
                pluralStringResource(R.plurals.folder_count, folders.size, folders.size),
            )
        }
        items(folders, key = { it.filterId }) { folder -> FolderIcon(folder, tree, onClick = { onOpen(folder) }) }
    }
}

/** A folder as an app icon: tinted tile, name and document count. All of it can be tapped. */
@Composable
private fun FolderIcon(folder: Folder, tree: CategoryTree, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
    ) {
        Box {
            CategoryTile(folder.style(tree), size = 60, shape = MaterialTheme.shapes.medium)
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

/** Top bar inside a folder: back, the category's icon and name, and how many documents it holds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderTopBar(folder: Folder, tree: CategoryTree, onBack: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) {
                SymbolIcon(R.drawable.ic_arrow_back, contentDescription = stringResource(R.string.back))
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryTile(folder.style(tree), size = 40)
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
private fun Folder.name(): String = category?.name ?: stringResource(R.string.no_category)

private fun Folder.style(tree: CategoryTree): CategoryStyle = category?.let(tree::styleOf) ?: NO_CATEGORY_STYLE

/** Where the open folder is: "Library › Bank › Fineco", each step tappable, always on one line. */
@Composable
fun FolderPath(path: List<Category>, onOpen: (Long?) -> Unit) {
    var showHidden by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 4.dp),
    ) {
        PathStep(stringResource(R.string.nav_library)) { onOpen(null) }
        PathArrow()
        // With more levels than fit, the ones in between go in a menu.
        val above = path.dropLast(1)
        if (above.size > 1) {
            Box {
                val description = stringResource(R.string.path_hidden_levels)
                PathStep("…", Modifier.semantics { contentDescription = description }) { showHidden = true }
                DropdownMenu(
                    expanded = showHidden,
                    onDismissRequest = { showHidden = false },
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    above.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(category.name) },
                            onClick = { showHidden = false; onOpen(category.id) },
                        )
                    }
                }
            }
            PathArrow()
        } else {
            above.forEach { category ->
                PathStep(category.name, Modifier.weight(1f, fill = false)) { onOpen(category.id) }
                PathArrow()
            }
        }
        Text(
            path.last().name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun PathStep(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PathArrow() = Icon(
    painterResource(R.drawable.ic_chevron_right),
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.size(14.dp),
)

/** The folders inside a folder, looking like [FolderGrid]; it scrolls with the documents below it. */
@Composable
fun SubfolderTiles(folders: List<Folder>, tree: CategoryTree, onOpen: (Folder) -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        SectionRow(
            stringResource(R.string.sub_categories),
            pluralStringResource(R.plurals.folder_count, folders.size, folders.size),
        )
        BoxWithConstraints {
            val columns = ((maxWidth + FOLDER_GAP) / (folderWidth() + FOLDER_GAP)).toInt().coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                folders.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(FOLDER_GAP)) {
                        row.forEach { folder ->
                            Box(Modifier.weight(1f)) { FolderIcon(folder, tree, onClick = { onOpen(folder) }) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** A section's name on the left and what it holds on the right. */
@Composable
fun SectionRow(label: String, count: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 2.dp)) {
        SectionLabel(label, Modifier.weight(1f))
        Text(count, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val FOLDER_GAP = 4.dp

/** The narrowest a folder can be: wider with larger text, so names keep whole words. */
@Composable
private fun folderWidth(): Dp = 80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
