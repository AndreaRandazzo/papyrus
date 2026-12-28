package io.github.andrearandazzo.papyrus.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Every change checks the names and writes in one transaction, so two can't step on each other. */
class CategoryRepository(private val database: PapyrusDatabase) {
    private val dao = database.categoryDao()

    val categories: Flow<List<Category>> = dao.observeAll()

    val tree: Flow<CategoryTree> = categories.map(::CategoryTree)

    /**
     * [icon] null means "pick from the name". Returns the new category's id, or null if [parentId]
     * already has one with that name or no longer exists.
     */
    suspend fun add(name: String, icon: String?, parentId: Long? = null): Long? = database.withTransaction {
        val tree = tree()
        if ((parentId != null && tree[parentId] == null) || tree.findIn(parentId, name) != null) return@withTransaction null
        dao.insert(Category(name = name.trim(), icon = icon, parentId = parentId))
    }

    /**
     * Returns false if another category in the same place already has that name. Renaming a starter
     * makes it the user's own: it stops following the app's language.
     */
    suspend fun update(category: Category, name: String, icon: String?): Boolean = database.withTransaction {
        val tree = tree()
        val current = tree[category.id] ?: return@withTransaction false
        val newName = name.trim()
        if (!tree.canRename(current.id, newName)) return@withTransaction false
        val starterKey = current.starterKey.takeIf { newName == current.name }
        dao.update(current.copy(name = newName, icon = icon, starterKey = starterKey))
        true
    }

    /**
     * Its documents and sub-categories move up to its parent. Returns false, changing nothing, if
     * a name clash has no valid choice (see [CategoryChange.delete]).
     */
    suspend fun delete(id: Long, choices: Map<Long, ClashChoice> = emptyMap()): Boolean =
        change { CategoryChange.delete(it, id, choices) }

    /** Deletes a category only if nothing is in it. */
    suspend fun deleteIfEmpty(id: Long) = database.withTransaction {
        val tree = tree()
        val category = tree[id] ?: return@withTransaction
        if (tree.childrenOf(id).isEmpty() && dao.countDocuments(id) == 0) dao.delete(category)
    }

    /** Moves a category, with everything in it. Returns false, changing nothing, as [delete] does. */
    suspend fun move(id: Long, newParentId: Long?, choices: Map<Long, ClashChoice> = emptyMap()): Boolean =
        change { CategoryChange.move(it, id, newParentId, choices) }

    /**
     * Renames untouched starter categories to [names] (starter key → name in the current language).
     * A starter whose new name is already used next to it keeps its current name.
     */
    suspend fun syncStarterNames(names: Map<String, String>) = database.withTransaction {
        for (category in dao.getAll()) {
            val wanted = names[category.starterKey ?: continue] ?: continue
            if (wanted == category.name) continue
            val tree = tree()
            if (tree.findIn(tree.parentIdOf(category.id), wanted, except = category.id) == null) {
                dao.update(category.copy(name = wanted))
            }
        }
    }

    private suspend fun change(plan: (CategoryTree) -> CategoryChange?): Boolean = database.withTransaction {
        val change = plan(tree()) ?: return@withTransaction false
        change.updated.forEach { dao.update(it) }
        // Documents first: deleting a category would leave them without one.
        change.documentMoves.forEach { (from, to) -> dao.moveDocuments(from, to) }
        change.removed.forEach { dao.delete(it) }
        true
    }

    private suspend fun tree() = CategoryTree(dao.getAll())
}
