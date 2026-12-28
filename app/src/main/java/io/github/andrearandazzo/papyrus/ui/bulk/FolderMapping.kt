package io.github.andrearandazzo.papyrus.ui.bulk

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.bulk.BulkImport
import io.github.andrearandazzo.papyrus.bulk.FolderChoice
import io.github.andrearandazzo.papyrus.bulk.ImportFolder
import io.github.andrearandazzo.papyrus.bulk.ImportPlan
import io.github.andrearandazzo.papyrus.bulk.ImportSession
import io.github.andrearandazzo.papyrus.ui.components.CategoryEditDialog
import io.github.andrearandazzo.papyrus.ui.components.CategoryPickerSheet
import io.github.andrearandazzo.papyrus.ui.components.ModalBottomSheet
import io.github.andrearandazzo.papyrus.ui.components.SectionLabel
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon
import io.github.andrearandazzo.papyrus.ui.components.treeIndent

/** Step 1: which category each folder becomes. */
@Composable
internal fun FolderMapping(importer: BulkImport, session: ImportSession, onBack: () -> Unit) {
    val plan by importer.plan.collectAsStateWithLifecycle()
    val root = plan.choices.folders.firstOrNull() ?: return
    // Folders with nothing to import in them or below would only be noise.
    val rows = remember(plan) {
        val depth = HashMap<Int, Int>()
        plan.choices.folders.forEach { folder -> depth[folder.id] = folder.parentId?.let { depth.getValue(it) + 1 } ?: -1 }
        plan.choices.folders.drop(1).filter { (plan.fileCounts[it.id] ?: 0) > 0 }.map { it to depth.getValue(it.id) }
    }
    var openFolder by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = { ImportTopBar(stringResource(R.string.import_folders_title), onBack) },
        bottomBar = {
            BottomActions {
                Text(
                    if (plan.newCategoryCount == 0) readyText(plan)
                    else pluralStringResource(R.plurals.import_new_categories, plan.newCategoryCount, plan.newCategoryCount) +
                        " · " + readyText(plan),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                )
                MainButton(stringResource(R.string.import_continue), importer::showReview, enabled = plan.files.isNotEmpty())
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    StepHeader(
                        step = stringResource(R.string.import_step_folders),
                        title = stringResource(R.string.import_folders_headline),
                        body = stringResource(R.string.import_folders_body),
                    )
                    RootCard(plan, root, session, onInclude = { included ->
                        importer.choose(root.id, if (included) FolderChoice.AsFolder else FolderChoice.IntoParent)
                    })
                }
            }
            items(rows, key = { (folder, _) -> folder.id }) { (folder, depth) ->
                FolderRow(plan, folder, depth, onClick = { openFolder = folder.id })
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }

    plan.choices.folders.firstOrNull { it.id == openFolder }?.let { folder ->
        FolderOptions(importer, plan, folder, onDismiss = { openFolder = null })
    }
}

@Composable
private fun readyText(plan: ImportPlan) = pluralStringResource(R.plurals.import_files, plan.ready.size, plan.ready.size)

@Composable
internal fun StepHeader(step: String, title: String, body: String) {
    SectionLabel(step, Modifier.padding(top = 8.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
    Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
    )
}

/** The chosen folder: how much is in it, and whether it's a category too. */
@Composable
private fun RootCard(plan: ImportPlan, root: ImportFolder, session: ImportSession, onInclude: (Boolean) -> Unit) {
    val total = plan.choices.files.size
    val folders = plan.choices.folders.size - 1
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
            .padding(16.dp),
    ) {
        SymbolIcon(R.drawable.ic_folder_open, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(root.name, style = MaterialTheme.typography.titleMedium)
            Text(
                pluralStringResource(R.plurals.import_files, total, total) + " · " +
                    pluralStringResource(R.plurals.import_folders, folders, folders),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    val included = plan.choices.folderChoices[root.id] == FolderChoice.AsFolder
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(included, role = Role.Switch, onValueChange = onInclude)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
    ) {
        Text(
            stringResource(R.string.import_include_root, root.name),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(checked = included, onCheckedChange = null)
    }
    val own = plan.choices.files.count { it.folderId == root.id }
    if (own > 0) {
        val place = plan.tree.pathName(plan.targetOf(root).categoryId) ?: stringResource(R.string.no_category)
        Note(pluralStringResource(R.plurals.import_root_files, own, own, place))
    }
    if (session.unreadableFolders > 0) {
        Note(pluralStringResource(R.plurals.import_unreadable_folders, session.unreadableFolders, session.unreadableFolders))
    }
    HorizontalDivider(Modifier.padding(top = 8.dp))
}

@Composable
internal fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

/** "Fineco · 38 files → Banca › Fineco [New]". */
@Composable
private fun FolderRow(plan: ImportPlan, folder: ImportFolder, depth: Int, onClick: () -> Unit) {
    val target = plan.targetOf(folder)
    val count = plan.fileCounts[folder.id] ?: 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp + treeIndent(depth), end = 16.dp, top = 10.dp, bottom = 10.dp),
    ) {
        val tile = if (depth == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        Box(Modifier.size(44.dp).background(tile, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
            SymbolIcon(R.drawable.ic_folder, contentDescription = null)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    pluralStringResource(R.plurals.import_files, count, count),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                if (target.skipped) {
                    Chip(stringResource(R.string.import_skipped), strong = false)
                } else {
                    Text(
                        "→ " + (plan.tree.pathName(target.categoryId) ?: stringResource(R.string.no_category)),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    target.categoryId?.let { id ->
                        Chip(stringResource(if (id < 0) R.string.import_new else R.string.import_existing), strong = id < 0)
                    }
                }
            }
        }
        SymbolIcon(R.drawable.ic_chevron_right, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Chip(text: String, strong: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (strong) colors.onPrimaryContainer else colors.onSurfaceVariant,
        modifier = Modifier
            .background(if (strong) colors.primaryContainer else colors.surfaceContainerHigh, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private enum class FolderDialog { OPTIONS, PICK, RENAME }

/** What to do with one folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderOptions(importer: BulkImport, plan: ImportPlan, folder: ImportFolder, onDismiss: () -> Unit) {
    var dialog by rememberSaveable { mutableStateOf(FolderDialog.OPTIONS) }
    val target = plan.targetOf(folder)
    val choose = { choice: FolderChoice -> importer.choose(folder.id, choice); onDismiss() }
    when (dialog) {
        FolderDialog.OPTIONS -> ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(folder.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
                Option(R.drawable.ic_category, stringResource(R.string.import_change_category)) { dialog = FolderDialog.PICK }
                val planned = plan.plannedIdOf(folder)
                if (target.categoryId == planned) {
                    Option(R.drawable.ic_edit, stringResource(R.string.import_rename_new)) { dialog = FolderDialog.RENAME }
                }
                val parent = plan.choices.folders.first { it.id == folder.parentId }
                val parentTarget = plan.targetOf(parent)
                val choice = plan.choices.folderChoices[folder.id] ?: FolderChoice.AsFolder
                if (choice != FolderChoice.IntoParent && !parentTarget.skipped) {
                    val place = plan.tree.pathName(parentTarget.categoryId) ?: stringResource(R.string.no_category)
                    Option(R.drawable.ic_arrow_up, stringResource(R.string.import_into_parent, place)) { choose(FolderChoice.IntoParent) }
                }
                if (choice != FolderChoice.AsFolder) {
                    Option(R.drawable.ic_history, stringResource(R.string.import_use_folder_name)) { choose(FolderChoice.AsFolder) }
                }
                if (choice != FolderChoice.Skip) {
                    Option(R.drawable.ic_close, stringResource(R.string.import_skip_folder)) { choose(FolderChoice.Skip) }
                }
            }
        }
        FolderDialog.PICK -> CategoryPickerSheet(
            tree = plan.tree,
            selectedId = target.categoryId,
            title = stringResource(R.string.choose_category),
            noneLabel = stringResource(R.string.no_category),
            onSelect = { id ->
                // Its own new category isn't a different place.
                if (id != target.categoryId || target.skipped) choose(FolderChoice.Into(id)) else onDismiss()
            },
            onDismiss = onDismiss,
            body = stringResource(R.string.import_change_category_body, folder.name),
            // A folder can't go inside a category that comes from itself.
            disabledIds = plan.plannedIdOf(folder).let { own -> if (plan.tree[own] != null) plan.tree.withDescendants(own) - own else emptySet() },
            onAdd = importer::addCategory,
        )
        FolderDialog.RENAME -> CategoryEditDialog(
            title = stringResource(R.string.import_rename_new),
            confirmLabel = stringResource(R.string.save),
            initialName = plan.tree[target.categoryId]?.name ?: folder.name,
            initialIcon = plan.tree[target.categoryId]?.icon,
            onSave = { name, icon -> importer.choose(folder.id, FolderChoice.Named(name, icon)); true },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun Option(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        SymbolIcon(icon, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
