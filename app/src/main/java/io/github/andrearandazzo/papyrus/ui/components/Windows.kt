package io.github.andrearandazzo.papyrus.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.DatePickerDialog as MaterialDatePickerDialog
import androidx.compose.material3.DropdownMenu as MaterialDropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties

/** Whether the app lock is covering the screen right now. */
val LocalAppLocked = staticCompositionLocalOf { false }

// Dialogs, sheets and menus are windows of their own: Android draws them above the screen, and so
// above the lock too. Papyrus uses these versions everywhere instead of Material's: they're hidden
// while it's locked and come back, as they were asked for, once it's unlocked.

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
) {
    if (LocalAppLocked.current) return
    MaterialAlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, icon = icon, title = title, text = text)
}

@Composable
fun Dialog(onDismissRequest: () -> Unit, properties: DialogProperties, content: @Composable () -> Unit) {
    if (LocalAppLocked.current) return
    ComposeDialog(onDismissRequest, properties, content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalAppLocked.current) return
    MaterialDatePickerDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalAppLocked.current) return
    MaterialModalBottomSheet(onDismissRequest, sheetState = sheetState, containerColor = containerColor, content = content)
}

@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    MaterialDropdownMenu(
        expanded && !LocalAppLocked.current, onDismissRequest, shape = shape, containerColor = containerColor, content = content,
    )
}
