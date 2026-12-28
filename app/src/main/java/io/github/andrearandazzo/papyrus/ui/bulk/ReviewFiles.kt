package io.github.andrearandazzo.papyrus.ui.bulk

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.bulk.BulkImport
import io.github.andrearandazzo.papyrus.bulk.ImportPlan
import io.github.andrearandazzo.papyrus.bulk.ImportSession
import io.github.andrearandazzo.papyrus.bulk.PlannedFile
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.DocumentFilter
import io.github.andrearandazzo.papyrus.ui.FileTile
import io.github.andrearandazzo.papyrus.ui.components.AlertDialog
import io.github.andrearandazzo.papyrus.ui.components.CategoryField
import io.github.andrearandazzo.papyrus.ui.components.CategoryPickerSheet
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon

private enum class ReviewFilter(@StringRes val label: Int, val accepts: (PlannedFile) -> Boolean) {
    ALL(R.string.filter_all, { true }),
    DUPLICATES(R.string.import_filter_duplicates, { it.file.supported && it.isDuplicate }),
    UNSUPPORTED(R.string.import_filter_unsupported, { !it.file.supported }),
    NO_CATEGORY(R.string.no_category, { it.file.supported && it.categoryId == null }),
}

/** With more files than this, only the first group starts open. */
private const val OPEN_ALL_UP_TO = 40

private class FileGroup(val categoryId: Long?, val files: List<PlannedFile>)

/** Step 2: every file with its title and category, before anything is copied. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewFiles(importer: BulkImport, session: ImportSession, onBack: () -> Unit) {
    val plan by importer.plan.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ReviewFilter.ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // Groups opened or closed by hand, against how they start.
    var toggled by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptySet<Int>()) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    val groups = remember(plan, filter, query) {
        val shown = plan.files.filter(filter.accepts).filter {
            query.isBlank() || DocumentFilter.matches("${it.title} ${it.file.name}", query).isNotEmpty()
        }
        val byCategory = shown.groupBy { it.categoryId }
        val everything = plan.tree.categories.map { it.id }.toSet()
        // Without a category first: those are the ones to look at.
        (listOf(null) + plan.tree.visible(everything).map { (category, _) -> category.id })
            .mapNotNull { id -> byCategory[id]?.let { FileGroup(id, it) } }
    }
    val shownFiles = groups.flatMap { it.files }
    val startOpen = filter != ReviewFilter.ALL || query.isNotBlank() || shownFiles.size <= OPEN_ALL_UP_TO
    fun isOpen(index: Int, group: FileGroup) = (startOpen || index == 0) != (group.categoryId.key() in toggled)

    val stopSelecting = { selecting = false; selected = emptySet() }
    BackHandler(enabled = selecting, onBack = stopSelecting)

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = {
                        Text(
                            pluralStringResource(R.plurals.import_selected, selected.size, selected.size),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = stopSelecting) {
                            SymbolIcon(R.drawable.ic_close, contentDescription = stringResource(android.R.string.cancel))
                        }
                    },
                    actions = {
                        val all = shownFiles.filter { it.file.supported }.map { it.file.id }.toSet()
                        TextButton(onClick = { selected = if (selected.containsAll(all)) emptySet() else all }) {
                            Text(stringResource(R.string.import_select_all))
                        }
                    },
                )
            } else {
                ImportTopBar(stringResource(R.string.import_review_title), onBack)
            }
        },
        bottomBar = {
            BottomActions {
                if (selecting) {
                    MainButton(stringResource(R.string.import_change_category), { moving = true }, enabled = selected.isNotEmpty())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(R.string.import_exclude to false, R.string.import_include to true).forEach { (label, included) ->
                            TextButton(
                                onClick = { importer.edit(selected) { it.copy(included = included) }; stopSelecting() },
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(label)) }
                        }
                    }
                } else {
                    val count = plan.ready.size
                    Text(
                        stringResource(R.string.import_originals_stay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    MainButton(pluralStringResource(R.plurals.import_start, count, count), importer::start, enabled = count > 0)
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    StepHeader(
                        step = stringResource(if (session.folderName != null) R.string.import_step_review else R.string.import_loose_review),
                        title = stringResource(R.string.import_review_headline),
                        body = stringResource(R.string.import_review_body),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewFilter.entries.forEach { entry ->
                            val count = plan.files.count(entry.accepts)
                            if (entry == ReviewFilter.ALL || count > 0 || entry == filter) {
                                FilterChip(
                                    selected = entry == filter,
                                    onClick = { filter = entry; toggled = emptySet() },
                                    label = { Text("${stringResource(entry.label)} ($count)") },
                                    leadingIcon = if (entry == filter) {
                                        { SymbolIcon(R.drawable.ic_check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    when (filter) {
                        ReviewFilter.DUPLICATES -> Note(stringResource(R.string.import_duplicates_note))
                        ReviewFilter.UNSUPPORTED -> Note(stringResource(R.string.import_unsupported_note))
                        else -> if (plan.suggestions.isNotEmpty() && !selecting) {
                            SuggestionsBar(plan.suggestions.size, onAcceptAll = { importer.accept(plan.suggestions) })
                        }
                    }
                    ListHeader(
                        count = shownFiles.size,
                        selecting = selecting,
                        searching = searching,
                        onSelect = { selecting = true },
                        onSearch = { searching = !searching; query = "" },
                    )
                    if (searching) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it; toggled = emptySet() },
                            placeholder = { Text(stringResource(R.string.import_search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        )
                    }
                }
            }
            if (shownFiles.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.import_no_files_here),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            groups.forEachIndexed { index, group ->
                val open = isOpen(index, group)
                item(key = "group-${group.categoryId}", contentType = "group") {
                    GroupHeader(plan.tree, group, open) {
                        val key = group.categoryId.key()
                        toggled = if (key in toggled) toggled - key else toggled + key
                    }
                }
                if (open) {
                    items(group.files, key = { it.file.id }, contentType = { "file" }) { planned ->
                        val id = planned.file.id
                        FileRow(
                            planned = planned,
                            suggestion = plan.suggestions[id]?.takeUnless { selecting }?.let { plan.tree.pathName(it) },
                            selection = if (selecting) id in selected else null,
                            onClick = {
                                if (!selecting) editing = id
                                else selected = if (id in selected) selected - id else selected + id
                            },
                            onLongClick = { selecting = true; selected = selected + id },
                            onInclude = { included -> importer.edit(listOf(id)) { it.copy(included = included) } },
                            onAccept = { plan.suggestions[id]?.let { importer.move(listOf(id), it) } },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    if (moving) {
        // Starts from where they all are, if it's the same place.
        val places = plan.files.filter { it.file.id in selected }.map { it.categoryId }.distinct()
        CategoryPickerSheet(
            tree = plan.tree,
            selectedId = places.singleOrNull(),
            title = stringResource(R.string.choose_category),
            noneLabel = stringResource(R.string.no_category),
            onSelect = { importer.move(selected, it); moving = false; stopSelecting() },
            onDismiss = { moving = false },
            onAdd = importer::addCategory,
        )
    }
    plan.files.firstOrNull { it.file.id == editing }?.let { planned ->
        FileDialog(importer, plan, planned, onDismiss = { editing = null })
    }
}

/** A set in saved state can't hold null: 0 is never a category's id. */
private fun Long?.key(): Long = this ?: 0

@Composable
private fun SuggestionsBar(count: Int, onAcceptAll: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        SymbolIcon(R.drawable.ic_lightbulb, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(
            pluralStringResource(R.plurals.import_suggestions, count, count),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAcceptAll) { Text(stringResource(R.string.import_accept_all)) }
    }
}

@Composable
private fun ListHeader(count: Int, selecting: Boolean, searching: Boolean, onSelect: () -> Unit, onSearch: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Text(
            pluralStringResource(R.plurals.import_files, count, count),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        if (!selecting) TextButton(onClick = onSelect) { Text(stringResource(R.string.import_select)) }
        IconButton(onClick = onSearch) {
            SymbolIcon(
                if (searching) R.drawable.ic_close else R.drawable.ic_search,
                contentDescription = stringResource(if (searching) R.string.clear_search else R.string.import_search),
            )
        }
    }
}

@Composable
private fun GroupHeader(tree: CategoryTree, group: FileGroup, open: Boolean, onToggle: () -> Unit) {
    val name = tree.pathName(group.categoryId) ?: stringResource(R.string.no_category)
    val action = stringResource(if (open) R.string.collapse_category else R.string.expand_category, name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = action, role = Role.Button, onClick = onToggle)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp),
    ) {
        SymbolIcon(if (open) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        SymbolIcon(R.drawable.ic_folder, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis,
            modifier = Modifier.weight(1f),
        )
        Text(group.files.size.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FileRow(
    planned: PlannedFile,
    suggestion: String?,
    /** Whether it's selected; null when not selecting. */
    selection: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onInclude: (Boolean) -> Unit,
    onAccept: () -> Unit,
) {
    val file = planned.file
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (selection == true) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .combinedClickable(
                enabled = file.supported,
                onClickLabel = stringResource(if (selection == null) R.string.edit_details else R.string.import_select),
                onLongClickLabel = stringResource(R.string.import_select),
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { if (selection != null) selected = selection },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            FileTile(file.uri, file.kind, Modifier.size(width = 44.dp, height = 52.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        planned.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (file.supported && selection == null) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painterResource(R.drawable.ic_edit),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    file.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                val status = when {
                    !file.supported -> stringResource(R.string.import_unsupported)
                    file.inLibrary != null -> stringResource(R.string.import_already_there, file.inLibrary)
                    planned.sameAs != null -> stringResource(R.string.import_same_as, planned.sameAs)
                    else -> null
                }
                if (status != null) {
                    Text(
                        status,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (file.supported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                !file.supported -> Spacer(Modifier.width(12.dp))
                selection == null -> {
                    val label = stringResource(R.string.import_include_file, planned.title)
                    Checkbox(planned.included, onInclude, Modifier.semantics { contentDescription = label })
                }
                else -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (selection) SymbolIcon(R.drawable.ic_check, contentDescription = null)
                    else Box(Modifier.size(20.dp).border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraSmall))
                }
            }
        }
        if (suggestion != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp),
            ) {
                SymbolIcon(R.drawable.ic_lightbulb, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "$suggestion?",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onAccept) { Text(stringResource(R.string.import_accept)) }
            }
        }
    }
}

/** Title and category of one file. */
@Composable
private fun FileDialog(importer: BulkImport, plan: ImportPlan, planned: PlannedFile, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(planned.title) }
    var categoryId by rememberSaveable { mutableStateOf(planned.categoryId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(planned.file.name, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.title)) },
                    isError = title.isBlank(),
                    supportingText = if (title.isBlank()) ({ Text(stringResource(R.string.title_required)) }) else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                CategoryField(plan.tree, categoryId, onSelect = { categoryId = it }, onAdd = importer::addCategory)
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    importer.edit(listOf(planned.file.id)) { it.copy(title = title.trim()) }
                    if (categoryId != planned.categoryId) importer.move(listOf(planned.file.id), categoryId)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
