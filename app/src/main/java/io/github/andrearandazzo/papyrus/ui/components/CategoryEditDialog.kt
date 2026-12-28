package io.github.andrearandazzo.papyrus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.andrearandazzo.papyrus.R
import kotlinx.coroutines.launch

/**
 * Asks for a category name and icon; stays open with an error if the name is taken.
 * Until the user taps an icon, the one suggested by the name is shown and nothing is saved,
 * so the category keeps following its name.
 */
@Composable
fun CategoryEditDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialIcon: String?,
    onSave: suspend (name: String, icon: String?) -> Boolean,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var picked by remember { mutableStateOf(CategoryIcon.fromKey(initialIcon)) }
    var nameTaken by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = picked ?: CategoryIcon.suggestedFor(name)
    val preview = categoryStyle(name, picked?.key)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                Modifier.size(48.dp).background(preview.tint.copy(alpha = 0.3f), MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(preview.icon), contentDescription = null)
            }
        },
        title = { Text(title, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(stringResource(R.string.category_name_hint))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameTaken = false },
                    label = { Text(stringResource(R.string.name)) },
                    isError = nameTaken,
                    supportingText = if (nameTaken) ({ Text(stringResource(R.string.category_exists)) }) else null,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                SectionLabel(stringResource(R.string.category_icon))
                IconPicker(selected = shown, onSelect = { picked = it })
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    scope.launch {
                        if (onSave(name, picked?.key)) onDismiss() else nameTaken = true
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun IconPicker(selected: CategoryIcon?, onSelect: (CategoryIcon) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CategoryIcon.entries.forEach { icon ->
            val isSelected = icon == selected
            val shape = MaterialTheme.shapes.small
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(if (isSelected) icon.tint.copy(alpha = 0.35f) else Color.Transparent)
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = shape,
                    )
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(icon) }),
            ) {
                Icon(painterResource(icon.drawable), contentDescription = stringResource(icon.label))
            }
        }
    }
}
