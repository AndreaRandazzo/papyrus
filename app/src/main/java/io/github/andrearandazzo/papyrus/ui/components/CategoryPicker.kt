package io.github.andrearandazzo.papyrus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.DocumentFilter

/** Neutral grey: "No category" isn't a category of its own. */
val NO_CATEGORY_STYLE = CategoryStyle(R.drawable.ic_cat_tray, Color(0xFF9A9C94))

/** Makes a category from a name, an icon (null: from the name) and a parent; null if the name is taken there. */
typealias AddCategory = suspend (name: String, icon: String?, parentId: Long?) -> Long?

/** A category's icon on a square of its color. */
@Composable
fun CategoryTile(style: CategoryStyle, size: Int, shape: Shape = MaterialTheme.shapes.small) {
    Box(
        Modifier.size(size.dp).background(style.tint.copy(alpha = 0.3f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(style.icon), contentDescription = null, modifier = Modifier.size((size / 2).dp))
    }
}

/** Like an app's notification badge: how many documents are expired or expire soon. */
@Composable
fun UrgentBadge(count: Int, modifier: Modifier = Modifier) {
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

/** How far a tree row is indented. Past three levels it stops, so deep names keep their space. */
fun treeIndent(depth: Int): Dp = (depth.coerceAtMost(3) * 16).dp

/** The arrow that shows or hides what's in a category; an empty space if there's nothing to show. */
@Composable
fun ExpandArrow(name: String, expanded: Boolean, visible: Boolean, onToggle: () -> Unit) {
    if (!visible) {
        Spacer(Modifier.width(48.dp))
        return
    }
    IconButton(onClick = onToggle) {
        SymbolIcon(
            if (expanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right,
            contentDescription = stringResource(if (expanded) R.string.collapse_category else R.string.expand_category, name),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A form field showing the chosen category's path; tapping it opens [CategoryPickerSheet]. */
@Composable
fun CategoryField(
    tree: CategoryTree,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: AddCategory,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val selected = tree[selectedId]
    val label = stringResource(R.string.category)
    val value = tree.pathName(selectedId) ?: stringResource(R.string.no_category)
    Box(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            // Not a text field to type in: the box on top of it takes the taps.
            enabled = false,
            label = { Text(label) },
            leadingIcon = { SymbolIcon((selected?.let(tree::styleOf) ?: NO_CATEGORY_STYLE).icon, contentDescription = null) },
            trailingIcon = { SymbolIcon(R.drawable.ic_chevron_down, contentDescription = null, modifier = Modifier.size(20.dp)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                disabledBorderColor = MaterialTheme.colorScheme.outline,
                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledLeadingIconColor = MaterialTheme.colorScheme.onSurface,
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            // TalkBack reads the box instead: one button, "Category, Bank › Fineco".
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
        Box(
            Modifier
                .matchParentSize()
                // The label sits on the border, half above it.
                .padding(top = 8.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .clickable(enabled = enabled, role = Role.DropdownList) { picking = true }
                .semantics { contentDescription = "$label, $value" },
        )
    }
    if (picking) {
        CategoryPickerSheet(
            tree = tree,
            selectedId = selectedId,
            title = stringResource(R.string.choose_category),
            noneLabel = stringResource(R.string.no_category),
            onSelect = { onSelect(it); picking = false },
            onDismiss = { picking = false },
            onAdd = onAdd,
        )
    }
}

/** One line of the picker's tree. */
private sealed interface PickerRow {
    data class Item(val category: Category, val depth: Int) : PickerRow
    /** "New category here", at the end of what's in [parent]. */
    data class AddHere(val parent: Category, val depth: Int) : PickerRow
}

/**
 * Picks a category from the tree, or none ([noneLabel], null). Used wherever a document gets a
 * category, and to move a category, where [disabledIds] can't be picked. With [onAdd], a category
 * that's missing can be made at any level, and is then picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
    tree: CategoryTree,
    selectedId: Long?,
    title: String,
    noneLabel: String,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
    body: String? = null,
    disabledIds: Set<Long> = emptySet(),
    onAdd: AddCategory? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Starts with the way to the current choice open.
    var expanded by remember { mutableStateOf(tree.pathOf(selectedId).map { it.id }.toSet()) }
    // The parent of the category being made; null inside the pair means the top level.
    var addingIn by remember { mutableStateOf<Pair<Boolean, Long?>>(false to null) }

    val rows = remember(tree, expanded, onAdd == null) {
        buildList {
            // Open categories whose contents are being listed, each closed by its "New category here".
            val open = ArrayDeque<Pair<Category, Int>>()
            fun closeDownTo(depth: Int) {
                while (open.isNotEmpty() && open.last().second >= depth) {
                    val (parent, parentDepth) = open.removeLast()
                    if (onAdd != null) add(PickerRow.AddHere(parent, parentDepth + 1))
                }
            }
            for ((category, depth) in tree.visible(expanded)) {
                closeDownTo(depth)
                add(PickerRow.Item(category, depth))
                if (category.id in expanded) open += category to depth
            }
            closeDownTo(0)
        }
    }
    val found = remember(tree, query) {
        if (query.isBlank()) null
        else tree.categories.filter { DocumentFilter.matches(it.name, query).isNotEmpty() }.sortedBy { tree.pathName(it.id) }
    }
    // Opens with the current choice in view: scrolled only if it's too far down to be seen.
    val selectedRow = rows.indexOfFirst { it is PickerRow.Item && it.category.id == selectedId }
    val listState = rememberLazyListState(if (selectedRow < 6) 0 else selectedRow - 2)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxHeight(0.85f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    SymbolIcon(R.drawable.ic_close, contentDescription = stringResource(android.R.string.cancel))
                }
            }
            if (body != null) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            CategorySearch(query, onChange = { query = it })
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (found != null) {
                    if (found.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.no_category_found),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(found, key = { it.id }) { category ->
                        PickerItem(
                            name = category.name,
                            style = tree.styleOf(category),
                            selected = category.id == selectedId,
                            enabled = category.id !in disabledIds,
                            path = tree.pathName(tree.parentIdOf(category.id)),
                            onClick = { onSelect(category.id) },
                            leading = { Spacer(Modifier.width(12.dp)) },
                        )
                    }
                    return@LazyColumn
                }
                item(key = "none") {
                    PickerItem(noneLabel, NO_CATEGORY_STYLE, selected = selectedId == null, onClick = { onSelect(null) }) {
                        Spacer(Modifier.width(48.dp))
                    }
                }
                items(
                    rows,
                    key = {
                        when (it) {
                            is PickerRow.Item -> it.category.id
                            is PickerRow.AddHere -> "add-${it.parent.id}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is PickerRow.Item -> {
                            val id = row.category.id
                            PickerItem(
                                name = row.category.name,
                                style = tree.styleOf(row.category),
                                selected = id == selectedId,
                                enabled = id !in disabledIds,
                                onClick = { onSelect(id) },
                            ) {
                                Spacer(Modifier.width(treeIndent(row.depth)))
                                ExpandArrow(
                                    row.category.name,
                                    expanded = id in expanded,
                                    // With onAdd there's always something in it: "New category here".
                                    visible = onAdd != null || tree.childrenOf(id).isNotEmpty(),
                                    onToggle = { expanded = if (id in expanded) expanded - id else expanded + id },
                                )
                            }
                        }
                        is PickerRow.AddHere -> AddRow(stringResource(R.string.new_category_here), row.depth) {
                            addingIn = true to row.parent.id
                        }
                    }
                }
                if (onAdd != null) {
                    item(key = "add") { AddRow(stringResource(R.string.new_top_category), depth = 0) { addingIn = true to null } }
                }
            }
        }
    }

    val (adding, parentId) = addingIn
    if (adding && onAdd != null) {
        CategoryEditDialog(
            title = tree[parentId]?.let { stringResource(R.string.new_category_in, it.name) }
                ?: stringResource(R.string.add_category),
            confirmLabel = stringResource(R.string.add),
            initialName = "",
            initialIcon = null,
            onSave = { name, icon ->
                val id = onAdd(name, icon, parentId)
                if (id != null) onSelect(id)
                id != null
            },
            onDismiss = { addingIn = false to null },
        )
    }
}

@Composable
private fun CategorySearch(query: String, onChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.search_categories)) },
        leadingIcon = { SymbolIcon(R.drawable.ic_search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    SymbolIcon(R.drawable.ic_close, contentDescription = stringResource(R.string.clear_search))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun PickerItem(
    name: String,
    style: CategoryStyle,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    path: String? = null,
    leading: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(end = 12.dp),
    ) {
        leading()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).alpha(if (enabled) 1f else 0.4f)) {
            CategoryTile(style, size = 36)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (path != null) {
                    Text(
                        path,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.StartEllipsis,
                    )
                }
            }
        }
        if (selected) SymbolIcon(R.drawable.ic_check, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AddRow(label: String, depth: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = treeIndent(depth) + 56.dp, end = 12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_add),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}
