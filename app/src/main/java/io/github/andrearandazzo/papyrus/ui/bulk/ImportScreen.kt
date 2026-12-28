package io.github.andrearandazzo.papyrus.ui.bulk

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrearandazzo.papyrus.PapyrusApp
import io.github.andrearandazzo.papyrus.R
import io.github.andrearandazzo.papyrus.bulk.BulkImport
import io.github.andrearandazzo.papyrus.bulk.ImportFailure
import io.github.andrearandazzo.papyrus.bulk.ImportOutcome
import io.github.andrearandazzo.papyrus.bulk.ImportSession
import io.github.andrearandazzo.papyrus.bulk.ImportStep
import io.github.andrearandazzo.papyrus.ui.components.AlertDialog
import io.github.andrearandazzo.papyrus.ui.components.PaperIllustration
import io.github.andrearandazzo.papyrus.ui.components.PrivacyNote
import io.github.andrearandazzo.papyrus.ui.components.SymbolIcon

/** From this many files on, picking or sharing them opens the review instead of adding them right away. */
const val REVIEW_FROM_FILES = 5

/**
 * Every step of importing a folder or many files; which one is up to [BulkImport], so leaving and
 * coming back finds it where it was. [onClose] leaves the screen, also when there's nothing to show.
 *
 * Shows only its own import: the shared one called [sharedId], or without it the app's own.
 */
@Composable
fun ImportScreen(onClose: () -> Unit, onChooseFolder: () -> Unit, sharedId: Long? = null) {
    val importer = (LocalContext.current.applicationContext as PapyrusApp).bulkImport
    val latest by importer.session.collectAsStateWithLifecycle()
    val current = latest?.takeIf { if (sharedId == null) !it.shared else it.id == sharedId }
    // No import: it was closed, or Android closed Papyrus meanwhile.
    LaunchedEffect(current == null) { if (current == null) onClose() }
    val session = current ?: return
    var confirmLeaving by rememberSaveable { mutableStateOf(false) }

    val leave = { importer.close(); onClose() }
    val askToLeave = { confirmLeaving = true }
    val onBack: () -> Unit = when (session.step) {
        is ImportStep.Reading, is ImportStep.Empty, ImportStep.Finished, ImportStep.Undone -> leave
        ImportStep.Folders -> askToLeave
        ImportStep.Review -> if (session.folderName != null) importer::showFolders else askToLeave
        is ImportStep.NoSpace -> importer::showReview
        // The import goes on. A share screen has to stay: Android lets it read the files only while it's open.
        is ImportStep.Running, ImportStep.Undoing -> if (session.shared) ({}) else onClose
    }
    BackHandler(onBack = onBack)

    when (val step = session.step) {
        is ImportStep.Reading -> Reading(session, step, onCancel = leave)
        is ImportStep.Empty -> Message(
            title = stringResource(R.string.import_folder),
            icon = R.drawable.ic_duo_folder,
            headline = stringResource(if (step.unreadable) R.string.import_unreadable_title else R.string.import_empty_title),
            body = stringResource(if (step.unreadable) R.string.import_unreadable_body else R.string.import_empty_body),
            onBack = leave,
        ) { MainButton(stringResource(R.string.import_choose_another), onChooseFolder) }
        ImportStep.Folders -> FolderMapping(importer, session, onBack)
        ImportStep.Review -> ReviewFiles(importer, session, onBack)
        is ImportStep.NoSpace -> NoSpace(step, onReview = importer::showReview, onCancel = leave)
        is ImportStep.Running -> Running(session, step, onLeave = onClose, onCancel = importer::cancel)
        ImportStep.Finished ->
            if (session.outcome.cancelled) Cancelled(session.outcome, onKeep = leave, onUndo = importer::undo)
            else Summary(importer, session, onClose = leave)
        ImportStep.Undoing -> Message(
            title = stringResource(R.string.import_undo),
            icon = R.drawable.ic_history,
            headline = stringResource(R.string.import_undoing),
            body = stringResource(R.string.import_originals_safe),
            onBack = null,
            extra = { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 24.dp)) },
        )
        ImportStep.Undone -> Message(
            title = stringResource(R.string.import_undo),
            icon = R.drawable.ic_check,
            headline = stringResource(R.string.import_undone),
            body = stringResource(R.string.import_originals_safe),
            onBack = leave,
        ) { MainButton(closeLabel(session), leave) }
    }

    if (confirmLeaving) {
        AlertDialog(
            onDismissRequest = { confirmLeaving = false },
            title = { Text(stringResource(R.string.import_leave_title)) },
            text = { Text(stringResource(R.string.import_leave_body)) },
            confirmButton = {
                Button(onClick = { confirmLeaving = false; leave() }) { Text(stringResource(R.string.import_leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeaving = false }) { Text(stringResource(R.string.import_keep_going)) }
            },
        )
    }
}

/** A shared import goes back to the app the files came from. */
@Composable
private fun closeLabel(session: ImportSession) =
    stringResource(if (session.shared) R.string.import_done_button else R.string.import_go_to_library)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportTopBar(title: String, onBack: (() -> Unit)?) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    SymbolIcon(R.drawable.ic_arrow_back, contentDescription = stringResource(R.string.back))
                }
            }
        },
    )
}

/** The step's main action, always at the bottom and always in reach. */
@Composable
internal fun BottomActions(content: @Composable ColumnScope.() -> Unit) {
    Column {
        HorizontalDivider()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            content = content,
        )
    }
}

@Composable
internal fun MainButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(label) }
}

/** A step that's mostly one message: picture, title, text and the buttons at the bottom. */
@Composable
private fun Message(
    title: String,
    @DrawableRes icon: Int,
    headline: String,
    body: String,
    onBack: (() -> Unit)?,
    extra: @Composable ColumnScope.() -> Unit = {},
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Scaffold(
        topBar = { ImportTopBar(title, onBack) },
        bottomBar = { if (actions != null) BottomActions(actions) },
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            PaperIllustration(icon, backColor = MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.height(28.dp))
            Text(headline, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            extra()
        }
    }
}

/** A quiet box for numbers and progress. */
@Composable
private fun InfoCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
        content = content,
    )
}

@Composable
private fun Reading(session: ImportSession, step: ImportStep.Reading, onCancel: () -> Unit) {
    val fromFolder = session.folderName != null
    Message(
        title = stringResource(if (fromFolder) R.string.import_folder else R.string.import_review_title),
        icon = R.drawable.ic_duo_search,
        headline = stringResource(if (fromFolder) R.string.import_reading_folder else R.string.import_reading_files),
        body = session.folderName.orEmpty(),
        onBack = onCancel,
        extra = {
            InfoCard {
                val toCheck = step.toCheck
                val files = pluralStringResource(R.plurals.import_files, step.files, step.files)
                Text(
                    when {
                        toCheck != null -> stringResource(R.string.import_checking, step.checked, toCheck)
                        fromFolder -> stringResource(
                            R.string.import_found, files, pluralStringResource(R.plurals.import_folders, step.folders, step.folders),
                        )
                        else -> files
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (toCheck != null) {
                    LinearProgressIndicator(progress = { step.checked.toFloat() / toCheck }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(
                    stringResource(R.string.import_only_reading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) { TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) } }
}

@Composable
private fun NoSpace(step: ImportStep.NoSpace, onReview: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    Message(
        title = stringResource(R.string.import_review_title),
        icon = R.drawable.ic_error,
        headline = stringResource(R.string.import_no_space_title),
        body = stringResource(R.string.import_no_space_body),
        onBack = onReview,
        extra = {
            InfoCard {
                NumberRow(stringResource(R.string.import_space_needed), size(step.needed))
                NumberRow(stringResource(R.string.import_space_available), size(step.available))
            }
            Text(
                stringResource(R.string.import_free_up, size(step.needed - step.available)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        },
    ) {
        MainButton(stringResource(R.string.import_review_selection), onReview)
        TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
    }
}

@Composable
private fun NumberRow(label: String, value: String, @DrawableRes icon: Int? = null, tint: Color = MaterialTheme.colorScheme.primary) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = tint)
            Spacer(Modifier.width(14.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Running(session: ImportSession, step: ImportStep.Running, onLeave: () -> Unit, onCancel: () -> Unit) {
    // The phone going to sleep would slow the import down, or stop it.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Message(
        title = stringResource(R.string.import_running_title),
        icon = R.drawable.ic_copy,
        headline = stringResource(R.string.import_running_headline),
        body = stringResource(R.string.import_originals_safe),
        onBack = onLeave.takeUnless { session.shared },
        extra = {
            InfoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.import_progress, step.done, step.total),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (step.total > 0) {
                        Text(
                            stringResource(R.string.import_percent, step.done * 100 / step.total),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { if (step.total == 0) 0f else step.done.toFloat() / step.total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (step.cancelling) stringResource(R.string.import_cancelling) else step.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            PrivacyNote(
                stringResource(if (session.shared) R.string.import_stay else R.string.import_can_leave),
                Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        },
    ) {
        if (!session.shared) {
            FilledTonalButton(onClick = onLeave, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.import_back_to_library))
            }
        }
        TextButton(onClick = onCancel, enabled = !step.cancelling) { Text(stringResource(R.string.import_cancel)) }
    }
}

@Composable
private fun Cancelled(outcome: ImportOutcome, onKeep: () -> Unit, onUndo: () -> Unit) {
    val count = outcome.imported.size
    Message(
        title = stringResource(R.string.import_cancelled),
        icon = R.drawable.ic_close,
        headline = pluralStringResource(R.plurals.import_imported, count, count),
        body = stringResource(if (count == 0) R.string.import_originals_safe else R.string.import_cancelled_body),
        onBack = onKeep,
    ) {
        if (count == 0) {
            MainButton(stringResource(R.string.import_done_button), onKeep)
        } else {
            MainButton(stringResource(R.string.import_keep), onKeep)
            TextButton(onClick = onUndo, colors = dangerColors()) { Text(stringResource(R.string.import_undo)) }
        }
    }
}

@Composable
private fun dangerColors() = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)

@Composable
private fun Summary(importer: BulkImport, session: ImportSession, onClose: () -> Unit) {
    val outcome = session.outcome
    var confirmUndo by rememberSaveable { mutableStateOf(false) }
    var confirmOriginals by rememberSaveable { mutableStateOf(false) }
    val failed = outcome.failed.entries.toList()
    val imported = outcome.imported.size
    val documents by importer.documentsNow.collectAsStateWithLifecycle(emptyList())
    val originals = remember(outcome, documents) { outcome.deletableOriginals(documents).size }

    Scaffold(
        topBar = { ImportTopBar(stringResource(R.string.import_summary_title), onClose) },
        bottomBar = {
            BottomActions {
                MainButton(closeLabel(session), onClose, enabled = !outcome.deletingOriginals)
                if (imported > 0 && outcome.originalsDeleted == null && !outcome.deletingOriginals) {
                    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { confirmUndo = true }) { Text(stringResource(R.string.import_undo)) }
                        if (originals > 0) {
                            TextButton(onClick = { confirmOriginals = true }, colors = dangerColors()) {
                                Text(stringResource(R.string.delete_originals))
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
                        .padding(20.dp),
                ) {
                    SymbolIcon(
                        if (imported > 0) R.drawable.ic_check else R.drawable.ic_info,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            stringResource(if (imported > 0) R.string.import_complete else R.string.import_nothing_added),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val deleted = outcome.originalsDeleted
                        Text(
                            when {
                                outcome.deletingOriginals -> stringResource(R.string.import_deleting_originals)
                                deleted == null -> stringResource(R.string.import_originals_safe)
                                deleted.second > 0 -> pluralStringResource(R.plurals.originals_not_deleted, deleted.second, deleted.second)
                                else -> pluralStringResource(R.plurals.originals_deleted, deleted.first, deleted.first)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
                ) {
                    val error = MaterialTheme.colorScheme.error
                    SummaryRow(R.string.import_row_imported, imported, R.drawable.ic_check)
                    if (outcome.duplicatesSkipped > 0) SummaryRow(R.string.import_row_duplicates, outcome.duplicatesSkipped, R.drawable.ic_copy)
                    if (outcome.unsupported > 0) SummaryRow(R.string.import_row_unsupported, outcome.unsupported, R.drawable.ic_file)
                    if (outcome.leftOut > 0) SummaryRow(R.string.import_row_left_out, outcome.leftOut, R.drawable.ic_close)
                    if (failed.isNotEmpty()) SummaryRow(R.string.import_row_failed, failed.size, R.drawable.ic_error, error)
                }
            }
            if (failed.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            stringResource(R.string.import_to_retry),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (failed.size > 1) {
                            TextButton(onClick = { importer.retry(outcome.failed.keys) }, enabled = !outcome.deletingOriginals) {
                                Text(stringResource(R.string.import_retry_all))
                            }
                        }
                    }
                }
            }
            items(failed, key = { it.key }) { (id, reason) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    SymbolIcon(R.drawable.ic_file, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            outcome.planned[id]?.file?.name.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                        Text(
                            stringResource(
                                when (reason) {
                                    ImportFailure.GONE -> R.string.import_failed_gone
                                    ImportFailure.NO_SPACE -> R.string.import_failed_space
                                    ImportFailure.UNREADABLE -> R.string.import_failed_unreadable
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { importer.retry(setOf(id)) }, enabled = !outcome.deletingOriginals) {
                        Text(stringResource(R.string.import_retry))
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (confirmUndo) {
        Confirm(
            title = stringResource(R.string.import_undo_title),
            body = pluralStringResource(R.plurals.import_undo_body, imported, imported),
            action = stringResource(R.string.import_undo),
            onConfirm = importer::undo,
            onDismiss = { confirmUndo = false },
        )
    }
    if (confirmOriginals) {
        val count = originals
        Confirm(
            title = pluralStringResource(R.plurals.delete_originals_title, count, count),
            body = stringResource(R.string.delete_originals_body),
            action = stringResource(R.string.delete_originals),
            onConfirm = importer::deleteOriginals,
            onDismiss = { confirmOriginals = false },
        )
    }
}

@Composable
private fun SummaryRow(label: Int, count: Int, @DrawableRes icon: Int, tint: Color = MaterialTheme.colorScheme.primary) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp).semantics(mergeDescendants = true) {}) {
        NumberRow(stringResource(label), count.toString(), icon, tint)
    }
}

@Composable
private fun Confirm(title: String, body: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = { onDismiss(); onConfirm() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
