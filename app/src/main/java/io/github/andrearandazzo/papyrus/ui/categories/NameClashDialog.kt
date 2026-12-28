package io.github.andrearandazzo.papyrus.ui.categories

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryChange
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.ClashChoice
import io.github.andrearandazzo.papyrus.data.NameClash
import io.github.andrearandazzo.papyrus.ui.components.AlertDialog
import io.github.andrearandazzo.papyrus.ui.components.CategoryTile
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon
import io.github.andrearandazzo.papyrus.ui.components.styleOf
import kotlinx.coroutines.launch

/**
 * Asks, for each category about to land next to one with the same name, whether to merge the two or
 * give the moving one another name. Nothing changes until every clash has a valid answer.
 */
@Composable
internal fun NameClashDialog(
    /** The category being deleted or moved. */
    category: Category,
    clashes: List<NameClash>,
    /** Where the clashing categories are going; null is the top level. */
    target: Long?,
    deleting: Boolean,
    tree: CategoryTree,
    /** Documents in a category, everything below included. */
    documentCount: (Long) -> Int,
    /** Returns false if it couldn't be done. */
    onConfirm: suspend (Map<Long, ClashChoice>) -> Boolean,
    onDismiss: () -> Unit,
) {
    var choices by remember { mutableStateOf(emptyMap<Long, ClashChoice>()) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val moving = remember(tree, category) { if (deleting) tree.childrenOf(category.id) else listOf(category) }
    val leaving = category.id.takeIf { deleting }
    fun badNames(choices: Map<Long, ClashChoice>) = CategoryChange.badNames(tree, moving, target, choices, leaving)

    /** "Insurance Bank", after where it comes from; numbered if that's taken too. */
    fun suggestedName(clash: NameClash): String {
        val from = if (deleting) category else tree[tree.parentIdOf(category.id)]
        val base = clash.moving.name
        return (listOfNotNull(from?.let { "$base ${it.name}" }).asSequence() + generateSequence(2) { it + 1 }.map { "$base $it" })
            .first { clash.moving.id !in badNames(choices + (clash.moving.id to ClashChoice.Rename(it))) }
    }

    val bad = badNames(choices)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.clash_title, clashes.size)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    if (deleting) stringResource(R.string.clash_body_delete, category.name)
                    else stringResource(R.string.clash_body_move),
                )
                clashes.forEach { clash ->
                    val id = clash.moving.id
                    ClashCard(
                        clash = clash,
                        tree = tree,
                        documentCount = documentCount,
                        choice = choices[id],
                        badName = id in bad,
                        onMerge = { choices = choices + (id to ClashChoice.Merge) },
                        onRename = { name -> choices = choices + (id to ClashChoice.Rename(name ?: suggestedName(clash))) },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !working && bad.isEmpty() && clashes.all { it.moving.id in choices },
                onClick = {
                    working = true
                    scope.launch {
                        if (onConfirm(choices)) onDismiss()
                        working = false
                    }
                },
            ) { Text(stringResource(if (deleting) R.string.delete_category else R.string.clash_resolve_move)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun ClashCard(
    clash: NameClash,
    tree: CategoryTree,
    documentCount: (Long) -> Int,
    choice: ClashChoice?,
    badName: Boolean,
    onMerge: () -> Unit,
    /** null asks for a suggested name. */
    onRename: (String?) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryLine(clash.moving, tree, documentCount(clash.moving.id))
            CategoryLine(clash.existing, tree, documentCount(clash.existing.id))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = choice == ClashChoice.Merge,
                    onClick = onMerge,
                    label = { Text(stringResource(R.string.clash_merge)) },
                )
                FilterChip(
                    selected = choice is ClashChoice.Rename,
                    onClick = { if (choice !is ClashChoice.Rename) onRename(null) },
                    leadingIcon = { SymbolIcon(R.drawable.ic_edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.rename)) },
                )
            }
            when (choice) {
                null -> Unit
                ClashChoice.Merge -> {
                    // One can contain the other (Home › Old › Home): don't count its documents twice.
                    val existingId = clash.existing.id
                    val inside = clash.moving.id in tree.withDescendants(existingId)
                    val total = documentCount(existingId) + if (inside) 0 else documentCount(clash.moving.id)
                    Text(
                        pluralStringResource(R.plurals.clash_merged_count, total, total) + ". " +
                            stringResource(R.string.clash_merge_kept),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                is ClashChoice.Rename -> OutlinedTextField(
                    value = choice.name,
                    onValueChange = { onRename(it) },
                    label = { Text(stringResource(R.string.clash_new_name)) },
                    isError = badName,
                    supportingText = if (badName && choice.name.isNotBlank()) {
                        { Text(stringResource(R.string.clash_name_taken)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Icon, name, and where it is with how many documents. */
@Composable
private fun CategoryLine(category: Category, tree: CategoryTree, documentCount: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CategoryTile(tree.styleOf(category), size = 36)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                category.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val place = tree.pathName(tree.parentIdOf(category.id)) ?: stringResource(R.string.top_level)
            Text(
                place + " · " + pluralStringResource(R.plurals.category_document_count, documentCount, documentCount),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
