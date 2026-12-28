package io.github.andrearandazzo.papyrus.data

import java.time.LocalDate

/**
 * One folder of the Library's Folders view: a category, or "No category" when [category] is null.
 * Both counts include everything below the category. [urgentCount] is how many of its documents
 * are expired or expiring soon (see [ExpiryGroups]).
 */
data class Folder(val category: Category?, val documentCount: Int, val urgentCount: Int) {
    /** The value of [DocumentFilter.categoryId] that shows this folder's documents. */
    val filterId: Long get() = category?.id ?: DocumentFilter.NO_CATEGORY

    companion object {
        /**
         * Every category as a folder, by id, in the tree's order; empty ones included so documents
         * can be added to them.
         */
        fun all(documents: List<Document>, tree: CategoryTree, today: LocalDate): Map<Long, Folder> {
            val byCategory = documents.groupBy { it.categoryId }
            return tree.categories.associate { category ->
                val inside = tree.withDescendants(category.id).flatMap { byCategory[it].orEmpty() }
                category.id to Folder(category, inside.size, ExpiryGroups.of(inside, today).urgentCount)
            }
        }

        /** "No category", or null if every document has one. */
        fun uncategorized(documents: List<Document>, today: LocalDate): Folder? {
            val inside = documents.filter { it.categoryId == null }
            return if (inside.isEmpty()) null else Folder(null, inside.size, ExpiryGroups.of(inside, today).urgentCount)
        }

        /** The top level of the Folders view; "No category" goes last. */
        fun of(
            documents: List<Document>,
            tree: CategoryTree,
            today: LocalDate,
            all: Map<Long, Folder> = all(documents, tree, today),
        ): List<Folder> {
            return tree.childrenOf(null).map { all.getValue(it.id) } + listOfNotNull(uncategorized(documents, today))
        }
    }
}
