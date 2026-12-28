package io.github.andrearandazzo.papyrus.ui.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryChange
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.Folder
import io.github.andrearandazzo.papyrus.data.NameClash
import io.github.andrearandazzo.papyrus.ui.components.CategoryEditDialog
import io.github.andrearandazzo.papyrus.ui.components.CategoryPickerSheet
import io.github.andrearandazzo.papyrus.ui.components.CategoryTile
import io.github.andrearandazzo.papyrus.ui.components.ExpandArrow
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon
import io.github.andrearandazzo.papyrus.ui.components.UrgentBadge
import io.github.andrearandazzo.papyrus.ui.components.styleOf
import io.github.andrearandazzo.papyrus.ui.components.treeIndent
import kotlinx.coroutines.launch

/** Which dialog is open, if any. */
private sealed interface CategoryDialog {
    /** [parent] null means a top-level category. */
    data class Add(val parent: Category?) : CategoryDialog
    data class Edit(val category: Category) : CategoryDialog
    data class Move(val category: Category) : CategoryDialog
    data class Delete(val category: Category) : CategoryDialog
    /** Deleting or moving [category] needs an answer about [clashes] first. */
    data class Clash(val category: Category, val clashes: List<NameClash>, val target: Long?, val deleting: Boolean) :
        CategoryDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    /** Shows a category's documents, in the Library. */
    onOpenCategory: (Long) -> Unit,
    viewModel: CategoriesViewModel = viewModel(factory = CategoriesViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tree = state.tree
    var dialog by remember { mutableStateOf<CategoryDialog?>(null) }
    var expanded by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val scope = rememberCoroutineScope()
    val rows = remember(tree, expanded) { visibleRows(tree, expanded.toSet()) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.categories), style = MaterialTheme.typography.titleLarge) })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dialog = CategoryDialog.Add(null) },
                shape = MaterialTheme.shapes.medium,
                icon = { SymbolIcon(R.drawable.ic_add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_category_button)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.categories_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            items(rows, key = { (category, _) -> category.id }) { (category, depth) ->
                val id = category.id
                CategoryItem(
                    category = category,
                    tree = tree,
                    folder = state.folders[id],
                    depth = depth,
                    expanded = id in expanded,
                    onToggle = { expanded = if (id in expanded) expanded - id else expanded + id },
                    onOpen = { onOpenCategory(id) },
                    onAction = { dialog = it },
                )
                HorizontalDivider(Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }

    when (val current = dialog) {
        null -> Unit
        is CategoryDialog.Add -> CategoryEditDialog(
            title = current.parent?.let { stringResource(R.string.new_category_in, it.name) }
                ?: stringResource(R.string.add_category),
            confirmLabel = stringResource(R.string.add),
            initialName = "",
            initialIcon = null,
            onSave = { name, icon ->
                viewModel.add(name, icon, current.parent?.id).also { added ->
                    // Show the new one.
                    if (added) current.parent?.let { expanded = (expanded + it.id).distinct() }
                }
            },
            onDismiss = { dialog = null },
        )
        is CategoryDialog.Edit -> CategoryEditDialog(
            title = stringResource(R.string.edit_category),
            confirmLabel = stringResource(R.string.save),
            initialName = current.category.name,
            initialIcon = current.category.icon,
            onSave = { name, icon -> viewModel.update(current.category, name, icon) },
            onDismiss = { dialog = null },
        )
        is CategoryDialog.Move -> CategoryPickerSheet(
            tree = tree,
            selectedId = tree.parentIdOf(current.category.id),
            title = stringResource(R.string.move_to),
            body = stringResource(R.string.move_to_body, current.category.name),
            noneLabel = stringResource(R.string.top_level),
            disabledIds = tree.withDescendants(current.category.id),
            onSelect = { target ->
                val clashes = CategoryChange.clashesOnMove(tree, current.category.id, target)
                if (clashes.isEmpty()) {
                    scope.launch { viewModel.move(current.category.id, target, emptyMap()) }
                    if (target != null) expanded = (expanded + target).distinct()
                    dialog = null
                } else {
                    dialog = CategoryDialog.Clash(current.category, clashes, target, deleting = false)
                }
            },
            onDismiss = { dialog = null },
        )
        is CategoryDialog.Delete -> DeleteDialog(
            category = current.category,
            tree = tree,
            directCount = state.directCounts[current.category.id] ?: 0,
            onConfirm = {
                val id = current.category.id
                val clashes = CategoryChange.clashesOnDelete(tree, id)
                if (clashes.isEmpty()) {
                    scope.launch { viewModel.delete(id, emptyMap()) }
                    dialog = null
                } else {
                    dialog = CategoryDialog.Clash(current.category, clashes, tree.parentIdOf(id), deleting = true)
                }
            },
            onDismiss = { dialog = null },
        )
        is CategoryDialog.Clash -> NameClashDialog(
            category = current.category,
            clashes = current.clashes,
            target = current.target,
            deleting = current.deleting,
            tree = tree,
            documentCount = { state.folders[it]?.documentCount ?: 0 },
            onConfirm = { choices ->
                val id = current.category.id
                if (current.deleting) viewModel.delete(id, choices) else viewModel.move(id, current.target, choices)
            },
            onDismiss = { dialog = null },
        )
    }
}

/** The tree as lines with their depth, showing only what's in [expanded] categories. */
private fun visibleRows(tree: CategoryTree, expanded: Set<Long>): List<Pair<Category, Int>> = buildList {
    fun addLevel(parentId: Long?, depth: Int) {
        for (category in tree.childrenOf(parentId)) {
            add(category to depth)
            if (category.id in expanded) addLevel(category.id, depth + 1)
        }
    }
    addLevel(null, 0)
}

/** The arrow only opens the branch; the rest of the row opens the category in the Library. */
@Composable
private fun CategoryItem(
    category: Category,
    tree: CategoryTree,
    folder: Folder?,
    depth: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onAction: (CategoryDialog) -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    // People without sub-categories get the plain list they had, with no room left for arrows.
    val hasTree = tree.childrenOf(null).size < tree.categories.size
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = if (hasTree) treeIndent(depth) else 20.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        if (hasTree) ExpandArrow(category.name, expanded, visible = tree.childrenOf(category.id).isNotEmpty(), onToggle)
        Box {
            CategoryTile(tree.styleOf(category), size = 44)
            if (folder != null && folder.urgentCount > 0) {
                UrgentBadge(folder.urgentCount, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(category.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val count = folder?.documentCount ?: 0
            Text(
                pluralStringResource(R.plurals.category_document_count, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { showMenu = true }) {
                SymbolIcon(R.drawable.ic_more_vert, contentDescription = stringResource(R.string.category_actions, category.name))
            }
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                shape = MaterialTheme.shapes.medium,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                @Composable
                fun action(icon: Int, label: Int, dialog: CategoryDialog) = DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { SymbolIcon(icon, contentDescription = null) },
                    onClick = { showMenu = false; onAction(dialog) },
                )
                action(R.drawable.ic_add, R.string.add_inside, CategoryDialog.Add(category))
                action(R.drawable.ic_edit, R.string.edit_name_and_icon, CategoryDialog.Edit(category))
                action(R.drawable.ic_folder_open, R.string.move_to, CategoryDialog.Move(category))
                action(R.drawable.ic_delete, R.string.delete, CategoryDialog.Delete(category))
            }
        }
    }
}

/** Says where everything in the category goes: nothing is lost. */
@Composable
private fun DeleteDialog(
    category: Category,
    tree: CategoryTree,
    /** Documents directly in it; those in its sub-categories stay where they are. */
    directCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val parent = tree[tree.parentIdOf(category.id)]
    val children = tree.childrenOf(category.id).size
    val sentences = buildList {
        if (directCount > 0) {
            add(
                if (parent != null) pluralStringResource(R.plurals.delete_moves_documents, directCount, directCount, parent.name)
                else pluralStringResource(R.plurals.delete_uncategorizes_documents, directCount, directCount),
            )
        }
        if (children > 0) {
            add(
                if (parent != null) pluralStringResource(R.plurals.delete_moves_categories, children, children, parent.name)
                else pluralStringResource(R.plurals.delete_raises_categories, children, children),
            )
        }
        add(stringResource(R.string.delete_category_kept))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { SymbolIcon(R.drawable.ic_delete, contentDescription = null) },
        title = { Text(stringResource(R.string.delete_category_title, category.name)) },
        text = { Text(sentences.joinToString("\n")) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.delete_category)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
