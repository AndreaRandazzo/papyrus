package io.github.andrearandazzo.papyrus.bulk

import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.DocumentKind

/** A folder being imported. Parents come before their children in every list. */
data class ImportFolder(val id: Int, val name: String, val parentId: Int?)

/** A file that can be imported. Nothing has been copied yet: [uri] is where it is now. */
data class ImportFile(
    val id: Int,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    /** null for files picked one by one. */
    val folderId: Int? = null,
    /** Whether the app that provides it lets Papyrus delete the original. */
    val canDelete: Boolean = false,
    /** Only worked out for files that could be duplicates: same size as another one. */
    val contentHash: String? = null,
    /** Title of the document in Papyrus with exactly the same content, if any. */
    val inLibrary: String? = null,
) {
    val kind: DocumentKind get() = DocumentKind.of(mimeType)
    val supported: Boolean get() = kind != DocumentKind.OTHER
}

/** Where a folder's files go. Its sub-folders go inside that, unless they have a choice of their own. */
sealed interface FolderChoice {
    /** A category called like the folder: the one already there, or a new one. */
    data object AsFolder : FolderChoice
    data class Named(val name: String, val icon: String?) : FolderChoice
    /** No category of its own. */
    data object IntoParent : FolderChoice
    data class Into(val categoryId: Long?) : FolderChoice
    data object Skip : FolderChoice
}

/** What the user changed about one file; null fields follow the defaults. */
data class FileEdit(
    val title: String? = null,
    val included: Boolean? = null,
    /** True if the user chose [categoryId] (null: no category) instead of the folder's. */
    val moved: Boolean = false,
    val categoryId: Long? = null,
)

/** Everything the user decides before importing. */
data class ImportChoices(
    val folders: List<ImportFolder> = emptyList(),
    val files: List<ImportFile> = emptyList(),
    val folderChoices: Map<Int, FolderChoice> = emptyMap(),
    /** Categories made in the picker, which exist only once the import needs them. */
    val added: List<Category> = emptyList(),
    val edits: Map<Int, FileEdit> = emptyMap(),
    /** Where files picked one by one go: the folder open in the Library, if any. */
    val looseCategoryId: Long? = null,
)

/** Where a folder ends up; [categoryId] can be a planned category. */
data class FolderTarget(val skipped: Boolean, val categoryId: Long?)

/** A file as it would be imported now. */
data class PlannedFile(
    val file: ImportFile,
    val title: String,
    val categoryId: Long?,
    val included: Boolean,
    /** Name of an earlier file of this import with the same content. */
    val sameAs: String?,
) {
    val isDuplicate: Boolean get() = file.inLibrary != null || sameAs != null
}

/**
 * Works out where every file goes from [choices] and the [existing] categories. Pure Kotlin, so the
 * rules are easy to unit test.
 *
 * Categories that don't exist yet are in [tree] with a negative id: the rest of the app can show and
 * pick them like any other, and nothing is created until the import starts.
 */
class ImportPlan(val choices: ImportChoices, existing: List<Category>) {
    private val planned = LinkedHashMap<Long, Category>()
    private val realById = existing.associateBy { it.id }
    private val addedById = choices.added.associateBy { it.id }
    private val folderById = choices.folders.associateBy { it.id }
    private val targets = HashMap<Int, FolderTarget>()
    /** Folders and added categories being worked out: needing one again means going around in a circle. */
    private val resolvingFolders = mutableSetOf<Int>()
    private val resolvingAdded = mutableSetOf<Long>()
    private val byPlace: MutableMap<Pair<Long?, String>, Long>

    init {
        val before = CategoryTree(existing)
        byPlace = existing.associateTo(HashMap()) { (before.parentIdOf(it.id) to CategoryTree.nameKey(it.name)) to it.id }
        choices.folders.forEach { resolve(it) }
        choices.added.forEach { categoryOf(it.id) }
    }

    /** Existing and planned categories together. */
    val tree = CategoryTree((existing + planned.values).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }))

    fun targetOf(folder: ImportFolder): FolderTarget = targets.getValue(folder.id)

    /** The files to review: all but those in skipped folders. */
    val files: List<PlannedFile> = buildList {
        val seen = HashMap<String, String>()
        for (file in choices.files) {
            val target = file.folderId?.let(targets::get) ?: FolderTarget(false, choices.looseCategoryId?.takeIf(::exists))
            if (target.skipped) continue
            val edit = choices.edits[file.id] ?: FileEdit()
            val sameAs = file.contentHash?.let(seen::get)
            val included = file.supported && (edit.included ?: (file.inLibrary == null && sameAs == null))
            // A copy that isn't imported doesn't make the next one a duplicate, or neither would be.
            if (included || file.inLibrary != null) file.contentHash?.let { seen.putIfAbsent(it, file.name) }
            add(
                PlannedFile(
                    file = file,
                    title = edit.title ?: titleOf(file.name),
                    categoryId = when {
                        !edit.moved -> target.categoryId
                        edit.categoryId == null -> null
                        // The category is gone: back to where the folder goes.
                        else -> categoryOf(edit.categoryId) ?: target.categoryId
                    },
                    included = included,
                    sameAs = sameAs,
                ),
            )
        }
    }

    /** What the import will copy. */
    val ready: List<PlannedFile> = files.filter { it.included }

    /** How many categories the import will make. */
    val newCategoryCount: Int =
        ready.mapNotNull { it.categoryId }.toSet().flatMap { tree.pathOf(it) }.map { it.id }.filter { it < 0 }.toSet().size

    /** Files in each folder and below it. */
    val fileCounts: Map<Int, Int> = HashMap<Int, Int>().also { counts ->
        for (file in choices.files) {
            var folder = file.folderId?.let(folderById::get)
            while (folder != null) {
                counts.merge(folder.id, 1, Int::plus)
                folder = folder.parentId?.let(folderById::get)
            }
        }
    }

    /** A likely category for files without one, by file id. */
    val suggestions: Map<Int, Long> by lazy {
        val suggest = CategorySuggester(tree)
        files.filter { it.categoryId == null && it.included && choices.edits[it.file.id]?.moved != true }
            .mapNotNull { planned -> suggest.forName(planned.file.name)?.let { planned.file.id to it } }
            .toMap()
    }

    /** The planned category [folder] would be, when it isn't one that already exists. */
    fun plannedIdOf(folder: ImportFolder): Long = FIRST_FOLDER_ID - folder.id

    private fun exists(id: Long) = id in realById || id in planned

    private fun resolve(folder: ImportFolder): FolderTarget = targets[folder.id] ?: run {
        val parent = folder.parentId?.let(folderById::get)?.let(::resolve) ?: FolderTarget(false, null)
        val choice = choices.folderChoices[folder.id] ?: defaultChoice(folder)
        resolvingFolders += folder.id
        val target = when (choice) {
            FolderChoice.Skip -> FolderTarget(true, null)
            FolderChoice.IntoParent -> parent
            is FolderChoice.Into -> {
                val id = choice.categoryId?.let(::categoryOf)
                // The category it was sent to isn't planned any more, or is inside this folder.
                if (choice.categoryId != null && id == null) asCategory(folder, folder.name, null, parent) else FolderTarget(false, id)
            }
            is FolderChoice.Named -> asCategory(folder, choice.name, choice.icon, parent)
            FolderChoice.AsFolder -> asCategory(folder, folder.name, null, parent)
        }
        resolvingFolders -= folder.id
        targets[folder.id] = target
        target
    }

    private fun asCategory(folder: ImportFolder, name: String, icon: String?, parent: FolderTarget): FolderTarget =
        if (parent.skipped || name.isBlank()) parent
        else FolderTarget(false, findOrPlan(plannedIdOf(folder), name, icon, parent.categoryId))

    /**
     * The category [id] stands for in [tree]: itself, or the one with the same name in the same place
     * that it became part of. Null if it's gone.
     */
    private fun categoryOf(id: Long): Long? {
        if (exists(id)) return id
        addedById[id]?.let { category ->
            if (!resolvingAdded.add(id)) return null
            return findOrPlan(id, category.name, category.icon, category.parentId?.let(::categoryOf)).also { resolvingAdded -= id }
        }
        val folder = folderById[(FIRST_FOLDER_ID - id).toInt()] ?: return null
        val path = generateSequence(folder) { it.parentId?.let(folderById::get) }
        if (path.any { it.id in resolvingFolders }) return null
        val target = resolve(folder)
        val choice = choices.folderChoices[folder.id] ?: defaultChoice(folder)
        // Sent elsewhere or skipped, the folder has no category of its own any more.
        val hasOwn = choice == FolderChoice.AsFolder || choice is FolderChoice.Named
        return if (exists(id)) id else target.categoryId.takeIf { hasOwn && !target.skipped }
    }

    private fun findOrPlan(id: Long, name: String, icon: String?, parentId: Long?): Long =
        byPlace.getOrPut(parentId to CategoryTree.nameKey(name)) {
            planned[id] = Category(id = id, name = name.trim(), icon = icon, parentId = parentId)
            id
        }

    companion object {
        /** Planned categories have negative ids; -1 is already "No category" elsewhere. */
        private const val FIRST_FOLDER_ID = -10L
        const val FIRST_ADDED_ID = -1_000_000_000L

        /** The chosen folder itself is just the container; its sub-folders are the categories. */
        fun defaultChoice(folder: ImportFolder): FolderChoice =
            if (folder.parentId == null) FolderChoice.IntoParent else FolderChoice.AsFolder

        /** "ricevuta_parcheggio.pdf" becomes "Ricevuta parcheggio". */
        fun titleOf(fileName: String): String {
            val words = fileName.substringBeforeLast('.').replace('_', ' ').trim().replace(Regex("\\s+"), " ")
            return words.replaceFirstChar { it.titlecase() }.ifEmpty { fileName }
        }
    }
}
