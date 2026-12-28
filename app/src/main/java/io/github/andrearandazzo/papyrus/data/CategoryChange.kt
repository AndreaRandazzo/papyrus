package io.github.andrearandazzo.papyrus.data

/** [moving] is about to land in a place that already has [existing], with the same name. */
data class NameClash(val moving: Category, val existing: Category)

/** What the user wants to do about a [NameClash]. */
sealed interface ClashChoice {
    /** One category with the contents of both; the one already there keeps its name and icon. */
    data object Merge : ClashChoice

    /** Keep both, giving the moving one another name. */
    data class Rename(val name: String) : ClashChoice
}

/**
 * Everything that deleting or moving a category changes, worked out before touching the database.
 * Documents are never deleted: [documentMoves] says where those of each removed category go.
 */
data class CategoryChange(
    val updated: List<Category>,
    val removed: List<Category>,
    /** From category id to category id; null means "No category". */
    val documentMoves: Map<Long, Long?>,
) {
    companion object {
        /** The clashes to ask about before deleting [id]: its sub-categories move up to its parent. */
        fun clashesOnDelete(tree: CategoryTree, id: Long): List<NameClash> =
            clashes(tree, tree.childrenOf(id), tree.parentIdOf(id), leaving = id)

        /** The clash to ask about before moving [id] into [newParentId], if any. */
        fun clashesOnMove(tree: CategoryTree, id: Long, newParentId: Long?): List<NameClash> =
            clashes(tree, listOfNotNull(tree[id]), newParentId, leaving = id)

        /** A category can go anywhere except inside itself or anything below it. */
        fun canMove(tree: CategoryTree, id: Long, newParentId: Long?): Boolean =
            newParentId == null || (tree[newParentId] != null && newParentId !in tree.withDescendants(id))

        /**
         * Deletes [id]; its documents and sub-categories move up to its parent. [choices] are by
         * the moving category's id. Null if a clash has no choice, or a new name is taken too.
         */
        fun delete(tree: CategoryTree, id: Long, choices: Map<Long, ClashChoice> = emptyMap()): CategoryChange? {
            val category = tree[id] ?: return null
            val parentId = tree.parentIdOf(id)
            val plan = Plan(tree)
            plan.remove(category, documentsTo = parentId)
            return plan.place(tree.childrenOf(id), parentId, choices)
        }

        /** Moves [id], with everything below it, into [newParentId]. Null as for [delete], or if it can't go there. */
        fun move(
            tree: CategoryTree,
            id: Long,
            newParentId: Long?,
            choices: Map<Long, ClashChoice> = emptyMap(),
        ): CategoryChange? {
            val category = tree[id] ?: return null
            if (!canMove(tree, id, newParentId)) return null
            return Plan(tree).place(listOf(category), newParentId, choices)
        }

        /**
         * Which of the new names in [choices] can't be used in [parentId], by the moving category's
         * id: blank, or taken by a category that's there or by another one moving there too.
         * [leaving] is the category being deleted, whose own name becomes free.
         */
        fun badNames(
            tree: CategoryTree,
            moving: List<Category>,
            parentId: Long?,
            choices: Map<Long, ClashChoice>,
            leaving: Long? = null,
        ): Set<Long> {
            val movingIds = moving.map { it.id }.toSet()
            val staying = tree.childrenOf(parentId)
                .filter { it.id != leaving && it.id !in movingIds }
                .map { CategoryTree.nameKey(it.name) }
            val arriving = moving.filter { choices[it.id] != ClashChoice.Merge }.associate { category ->
                val name = (choices[category.id] as? ClashChoice.Rename)?.name ?: category.name
                category.id to CategoryTree.nameKey(name)
            }
            return arriving.filter { (id, name) ->
                choices[id] is ClashChoice.Rename &&
                    (name.isEmpty() || name in staying || arriving.any { it.key != id && it.value == name })
            }.keys
        }

        private fun clashes(tree: CategoryTree, moving: List<Category>, parentId: Long?, leaving: Long): List<NameClash> =
            moving.mapNotNull { category ->
                tree.findIn(parentId, category.name, except = leaving)?.let { NameClash(category, it) }
            }
    }

    /** Works on a copy of the categories, then lists what's different. */
    private class Plan(private val before: CategoryTree) {
        private val now = before.categories.associateByTo(LinkedHashMap()) { it.id }
        private val removed = mutableListOf<Category>()
        private val documentMoves = LinkedHashMap<Long, Long?>()

        private fun childrenOf(parentId: Long?) = now.values.filter { it.parentId == parentId }
        private fun findIn(parentId: Long?, name: String, except: Long) =
            childrenOf(parentId).firstOrNull { it.id != except && CategoryTree.sameName(it.name, name) }

        init {
            // Work with the parents the tree really shows (see CategoryTree on odd data).
            before.categories.forEach { now[it.id] = it.copy(parentId = before.parentIdOf(it.id)) }
        }

        fun remove(category: Category, documentsTo: Long?) {
            now.remove(category.id)
            removed += category
            documentMoves[category.id] = documentsTo
        }

        fun place(moving: List<Category>, parentId: Long?, choices: Map<Long, ClashChoice>): CategoryChange? {
            if (badNames(CategoryTree(now.values.toList()), moving, parentId, choices).isNotEmpty()) return null
            val movingIds = moving.map { it.id }.toSet()
            val staying = childrenOf(parentId).filter { it.id !in movingIds }
            for (category in moving) {
                val existing = staying.firstOrNull { CategoryTree.sameName(it.name, category.name) }
                val placed = now.getValue(category.id).copy(parentId = parentId)
                if (existing == null) {
                    now[category.id] = placed
                    continue
                }
                when (val choice = choices[category.id] ?: return null) {
                    // Renamed by the user: it no longer follows the app's language.
                    is ClashChoice.Rename -> now[category.id] = placed.copy(name = choice.name.trim(), starterKey = null)
                    ClashChoice.Merge -> merge(category, existing)
                }
            }
            val updated = now.values.filter { it != before[it.id] }
            return CategoryChange(updated, removed, documentMoves)
        }

        /** Same-named sub-categories merge too, all the way down. */
        private fun merge(category: Category, into: Category) {
            val inside = childrenOf(category.id)
            remove(category, documentsTo = into.id)
            for (child in inside) {
                val same = findIn(into.id, child.name, except = child.id)
                if (same == null) now[child.id] = child.copy(parentId = into.id) else merge(child, same)
            }
        }
    }
}
