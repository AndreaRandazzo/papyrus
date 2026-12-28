package io.github.andrearandazzo.papyrus.bulk

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryRepository
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.Document
import io.github.andrearandazzo.papyrus.data.DocumentRepository
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportFailure { GONE, NO_SPACE, UNREADABLE }

/** Where an import is. */
sealed interface ImportStep {
    /** [checked] of [toCheck] files compared to find duplicates; before that, [toCheck] is null. */
    data class Reading(val files: Int = 0, val folders: Int = 0, val checked: Int = 0, val toCheck: Int? = null) : ImportStep
    /** Nothing to import; [unreadable] if the folder couldn't be opened at all. */
    data class Empty(val unreadable: Boolean) : ImportStep
    data object Folders : ImportStep
    data object Review : ImportStep
    data class NoSpace(val needed: Long, val available: Long) : ImportStep
    data class Running(val done: Int, val total: Int, val fileName: String = "", val cancelling: Boolean = false) : ImportStep
    data object Finished : ImportStep
    data object Undoing : ImportStep
    data object Undone : ImportStep
}

/** What the import did so far. */
data class ImportOutcome(
    val planned: Map<Int, PlannedFile> = emptyMap(),
    /** The copies made, by file id. */
    val imported: Map<Int, ImportedCopy> = emptyMap(),
    val failed: Map<Int, ImportFailure> = emptyMap(),
    val duplicatesSkipped: Int = 0,
    val unsupported: Int = 0,
    val leftOut: Int = 0,
    val cancelled: Boolean = false,
    /** Set once the user asked to delete the originals: how many were, and how many couldn't be. */
    val originalsDeleted: Pair<Int, Int>? = null,
    val deletingOriginals: Boolean = false,
) {
    /**
     * The originals that can go: those whose copy is still in Papyrus. The user may have deleted a
     * document, or replaced its file, since it was imported; then the original is the only one left.
     */
    fun deletableOriginals(documents: List<Document>): List<String> {
        if (originalsDeleted != null) return emptyList()
        val files = documents.associate { it.id to it.fileName }
        return imported.filterValues { files[it.documentId] == it.fileName }.keys
            .mapNotNull { planned[it]?.file }.filter { it.canDelete }.map { it.uri }
    }
}

/** A document made by an import, and its file in Papyrus's storage. */
data class ImportedCopy(val documentId: Long, val fileName: String)

data class ImportSession(
    /** Tells this import from any other, before or after it. */
    val id: Long,
    /** The chosen folder's name; null for files picked one by one. */
    val folderName: String?,
    /** Started from another app's share menu: it lasts as long as that screen. */
    val shared: Boolean,
    val step: ImportStep = ImportStep.Reading(),
    val unreadableFolders: Int = 0,
    val outcome: ImportOutcome = ImportOutcome(),
)

/**
 * Imports a folder or many files at once, letting the user review everything first. One at a time,
 * for the whole app: it keeps going when its screen is closed, while Papyrus is running.
 */
class BulkImport(
    private val context: Context,
    private val documents: DocumentRepository,
    private val categories: CategoryRepository,
    private val scope: CoroutineScope,
) {
    private val reader = ImportReader(context, documents)
    private var reading: Job? = null
    private val ids = AtomicLong(System.currentTimeMillis())

    /** The plan being carried out: retrying a file puts it where it was going. */
    private var runningPlan: ImportPlan? = null

    /** A shared import whose screen is gone: it ends as soon as the file being copied is done. */
    @Volatile private var abandoned: Long? = null

    @Volatile private var cancelRequested = false

    /** Planned category ids → the real ones, once made. */
    private val made = HashMap<Long, Long>()

    private val _session = MutableStateFlow<ImportSession?>(null)

    /** null when there's no import. */
    val session: StateFlow<ImportSession?> = _session.asStateFlow()

    private val _finishedRuns = MutableStateFlow(0)

    /** Goes up each time files have been copied, so the Library can show them from the top. */
    val finishedRuns: StateFlow<Int> = _finishedRuns.asStateFlow()

    /** What's in Papyrus now, to know which originals still have a copy. */
    val documentsNow: Flow<List<Document>> = documents.documents

    private val choices = MutableStateFlow(ImportChoices())

    /** What would be imported now; follows every choice. */
    val plan: StateFlow<ImportPlan> = combine(choices, categories.categories.distinctUntilChanged()) { choices, existing ->
        ImportPlan(choices, existing).also { it.suggestions }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), ImportPlan(ImportChoices(), emptyList()))

    /** True while files are being copied or removed: a new import has to wait. */
    val isBusy: Boolean
        get() = _session.value.let {
            it?.step is ImportStep.Running || it?.step is ImportStep.Undoing || it?.outcome?.deletingOriginals == true
        }

    init {
        // Left from an import that Android interrupted by closing Papyrus.
        releaseFolders()
    }

    /** True if a new import wouldn't take the place of one the user is still working on. */
    val canStart: Boolean
        get() = _session.value.let {
            it == null || !it.shared && !isBusy &&
                (it.step == ImportStep.Finished || it.step == ImportStep.Undone || it.step is ImportStep.Empty)
        }

    /** Takes the place of the current import, if any: check [canStart] first, or ask the user. */
    fun startFolder(tree: Uri) {
        if (isBusy) return
        close()
        // Keeps the folder readable if the screen that asked for it goes away; released by close().
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(tree, flags)
        } catch (e: SecurityException) {
            Log.w(TAG, "The folder is readable only while Papyrus is open", e)
        }
        val id = ids.incrementAndGet()
        _session.value = ImportSession(id, folderName = "", shared = false)
        reading = scope.launch {
            val name = reader.folderName(tree)
            update(id) { it.copy(folderName = name) }
            val contents = reader.readFolder(tree) { files, folders -> onRead(id, files, folders) }
            val files = reader.findDuplicates(contents.files) { done, total -> onChecked(id, done, total) }
            if (_session.value?.id != id) return@launch
            // Without sub-folders to turn into categories, the chosen folder is the category.
            val onlyFolder = files.all { it.folderId == 0 }
            choices.value = ImportChoices(
                folders = contents.folders,
                files = files,
                folderChoices = if (onlyFolder) mapOf(0 to FolderChoice.AsFolder) else emptyMap(),
            )
            update(id) {
                it.copy(
                    unreadableFolders = contents.unreadable,
                    step = if (files.isEmpty()) ImportStep.Empty(contents.unreadable > 0) else ImportStep.Folders,
                )
            }
        }
    }

    /** Like [startFolder]. Returns the import's id, or null if it couldn't start. */
    fun startFiles(uris: List<Uri>, categoryId: Long?, shared: Boolean): Long? {
        if (isBusy) return null
        close()
        val id = ids.incrementAndGet()
        _session.value = ImportSession(id, folderName = null, shared = shared)
        reading = scope.launch {
            val read = reader.readFiles(uris) { files, folders -> onRead(id, files, folders) }
            val files = reader.findDuplicates(read) { done, total -> onChecked(id, done, total) }
            if (_session.value?.id != id) return@launch
            choices.value = ImportChoices(files = files, looseCategoryId = categoryId)
            update(id) { it.copy(step = ImportStep.Review) }
        }
        return id
    }

    /** The screen of the shared import [id] was closed from outside: its files can't be read any more. */
    fun abandon(id: Long) {
        if (_session.value?.id != id) return
        abandoned = id
        cancel()
        close()
    }

    /** Changes the import [id] only if it's still the current one: a slow app can answer after it was closed. */
    private fun update(id: Long, change: (ImportSession) -> ImportSession) =
        _session.update { if (it?.id == id) change(it) else it }

    private fun onRead(id: Long, files: Int, folders: Int) = update(id) { it.copy(step = ImportStep.Reading(files, folders)) }

    private fun onChecked(id: Long, done: Int, total: Int) = update(id) { session ->
        val now = session.step as? ImportStep.Reading ?: return@update session
        session.copy(step = now.copy(checked = done, toCheck = total))
    }

    private fun closeIfAbandoned() {
        if (_session.value?.id == abandoned) close()
    }

    private fun step(step: ImportStep) = _session.update { it?.copy(step = step) }

    /** Ends the import and forgets it; what was imported stays. Does nothing while files are being copied. */
    fun close() {
        if (isBusy) return
        reading?.cancel()
        reading = null
        _session.value = null
        choices.value = ImportChoices()
        made.clear()
        runningPlan = null
        releaseFolders()
    }

    private fun releaseFolders() {
        val resolver = context.contentResolver
        // Only the folders of imports are ever kept.
        resolver.persistedUriPermissions.forEach {
            val flags = (if (it.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (it.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            try {
                resolver.releasePersistableUriPermission(it.uri, flags)
            } catch (e: SecurityException) {
                Log.w(TAG, "Permission already gone", e)
            }
        }
    }

    // Choices, step 1: folders.

    fun choose(folderId: Int, choice: FolderChoice) =
        choices.update { it.copy(folderChoices = it.folderChoices + (folderId to choice)) }

    fun showReview() = step(ImportStep.Review)

    fun showFolders() = step(ImportStep.Folders)

    /** Plans a category; it's made only if the import puts something in it. Returns null if the name is taken. */
    suspend fun addCategory(name: String, icon: String?, parentId: Long?): Long? {
        val now = ImportPlan(choices.value, categories.categories.first())
        if (now.tree.findIn(parentId, name) != null) return null
        val id = ImportPlan.FIRST_ADDED_ID - choices.value.added.size
        choices.update { it.copy(added = it.added + Category(id = id, name = name.trim(), icon = icon, parentId = parentId)) }
        return id
    }

    // Choices, step 2: files.

    fun edit(fileIds: Collection<Int>, change: (FileEdit) -> FileEdit) = choices.update { now ->
        now.copy(edits = now.edits + fileIds.associateWith { change(now.edits[it] ?: FileEdit()) })
    }

    fun move(fileIds: Collection<Int>, categoryId: Long?) = edit(fileIds) { it.copy(moved = true, categoryId = categoryId) }

    fun accept(suggestions: Map<Int, Long>) = choices.update { now ->
        now.copy(edits = now.edits + suggestions.mapValues { (id, category) -> (now.edits[id] ?: FileEdit()).copy(moved = true, categoryId = category) })
    }

    // The import.

    fun start() {
        if (_session.value?.step != ImportStep.Review) return
        step(ImportStep.Running(0, 0))
        cancelRequested = false
        scope.launch {
            val plan = ImportPlan(choices.value, categories.categories.first())
            val needed = plan.ready.sumOf { it.file.sizeBytes } + SPACE_MARGIN
            val available = context.filesDir.usableSpace
            if (needed > available) {
                step(ImportStep.NoSpace(needed, available))
                return@launch
            }
            val leftOut = plan.files.filter { !it.included }
            _session.update {
                it?.copy(
                    outcome = ImportOutcome(
                        planned = plan.ready.associateBy { file -> file.file.id },
                        duplicatesSkipped = leftOut.count { file -> file.file.supported && file.isDuplicate },
                        unsupported = leftOut.count { file -> !file.file.supported },
                        leftOut = leftOut.count { file -> file.file.supported && !file.isDuplicate },
                    ),
                )
            }
            runningPlan = plan
            run(plan, plan.ready)
        }
    }

    /** Tries the failed files again. */
    fun retry(fileIds: Set<Int>) {
        val session = _session.value ?: return
        val plan = runningPlan ?: return
        if (session.step != ImportStep.Finished || isBusy) return
        val files = fileIds.mapNotNull { session.outcome.planned[it] }
        step(ImportStep.Running(0, files.size))
        cancelRequested = false
        scope.launch { run(plan, files) }
    }

    /** Stops after the file being copied, so none is left half done. */
    fun cancel() {
        cancelRequested = true
        _session.update { session ->
            val running = session?.step as? ImportStep.Running ?: return@update session
            session.copy(step = running.copy(cancelling = true))
        }
    }

    private suspend fun run(plan: ImportPlan, files: List<PlannedFile>) {
        val places = Places(plan, categories.tree.first())
        for ((done, planned) in files.withIndex()) {
            if (cancelRequested) break
            step(ImportStep.Running(done, files.size, planned.file.name, cancelRequested))
            val id = planned.file.id
            try {
                suspend fun copy() = documents.import(
                    Uri.parse(planned.file.uri), places.realCategory(planned.categoryId), planned.title, planned.file.mimeType,
                )
                val document = try {
                    copy()
                } catch (e: SQLiteConstraintException) {
                    // The category was deleted meanwhile: once more, with the categories there are now.
                    places.tree = categories.tree.first()
                    copy()
                }
                outcome { it.copy(imported = it.imported + (id to ImportedCopy(document.id, document.fileName)), failed = it.failed - id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "A file couldn't be imported", e)
                outcome { it.copy(failed = it.failed + (id to failureOf(e))) }
            }
        }
        _finishedRuns.update { it + 1 }
        _session.update { session ->
            session?.copy(
                step = ImportStep.Finished,
                // Not if everything was done by the time it stopped.
                outcome = session.outcome.let { it.copy(cancelled = cancelRequested && it.imported.size + it.failed.size < it.planned.size) },
            )
        }
        closeIfAbandoned()
    }

    private fun outcome(change: (ImportOutcome) -> ImportOutcome) =
        _session.update { it?.copy(outcome = change(it.outcome)) }

    /** Turns planned categories into real ones during a run. */
    private inner class Places(private val plan: ImportPlan, var tree: CategoryTree) {
        /** The category to import into, making it (and those above it) if it's still only planned. */
        suspend fun realCategory(id: Long?): Long? {
            if (id == null) return null
            // Deleted from the app while the import was running: no category rather than an error.
            if (id > 0) return id.takeIf { tree[id] != null }
            made[id]?.let { real -> if (tree[real] != null) return real }
            val category = plan.tree[id] ?: return null
            val parentId = realCategory(plan.tree.parentIdOf(id))
            val real = categories.add(category.name, category.icon, parentId)
            tree = categories.tree.first()
            if (real != null) {
                made[id] = real
                return real
            }
            return tree.findIn(parentId, category.name)?.id
        }
    }

    private fun failureOf(e: Exception): ImportFailure {
        val causes = generateSequence<Throwable>(e) { it.cause }.take(10).toList()
        return when {
            causes.any { it is ErrnoException && it.errno == OsConstants.ENOSPC } -> ImportFailure.NO_SPACE
            // Inside a chosen folder, Android reports a missing file only in the message.
            causes.any { it is FileNotFoundException || it.message.orEmpty().contains("FileNotFoundException") } -> ImportFailure.GONE
            else -> ImportFailure.UNREADABLE
        }
    }

    /** Removes the documents this import added, and the categories it made if nothing else is in them. */
    fun undo() {
        val session = _session.value ?: return
        // With the originals gone, Papyrus has the only copies.
        if (session.step != ImportStep.Finished || session.outcome.originalsDeleted != null || isBusy) return
        step(ImportStep.Undoing)
        scope.launch {
            val ids = session.outcome.imported.values.map { it.documentId }.toSet()
            documents.all().filter { it.id in ids }.forEach { documents.delete(it) }
            // The deepest first: they're made from the top down, so with rising ids.
            made.values.sortedDescending().forEach { categories.deleteIfEmpty(it) }
            step(ImportStep.Undone)
            closeIfAbandoned()
        }
    }

    fun deleteOriginals() {
        val outcome = _session.value?.outcome ?: return
        if (isBusy || outcome.originalsDeleted != null) return
        // Set at once: from here on the import can't be undone.
        outcome { it.copy(deletingOriginals = true) }
        scope.launch {
            val uris = outcome.deletableOriginals(documents.all()).map(Uri::parse)
            val deleted = documents.deleteOriginals(uris)
            outcome { it.copy(originalsDeleted = deleted to uris.size - deleted, deletingOriginals = false) }
            closeIfAbandoned()
        }
    }

    private companion object {
        const val TAG = "BulkImport"
        /** Left free for the database, previews and the rest of the phone. */
        const val SPACE_MARGIN = 50L * 1024 * 1024
    }
}
