package io.github.andrearandazzo.papyrus.data

import java.text.Normalizer
import java.util.Locale

/**
 * Categories as a tree: "Bank" can contain "Fineco", which can contain "Cards", and so on.
 * Children keep the order of the list. Pure Kotlin, so the rules are easy to unit test.
 *
 * Never fails on odd data: a category whose parent doesn't exist, or that would end up inside
 * itself, counts as top-level, so it can't disappear from the app.
 */
class CategoryTree(val categories: List<Category>) {
    private val byId = categories.associateBy { it.id }
    private val parents: Map<Long, Long?> = categories.associate { it.id to validParent(it) }
    private val children: Map<Long?, List<Category>> = categories.groupBy { parents[it.id] }

    operator fun get(id: Long?): Category? = id?.let(byId::get)

    /** The categories directly inside [parentId]; null gives the top-level ones. */
    fun childrenOf(parentId: Long?): List<Category> = children[parentId].orEmpty()

    fun parentIdOf(id: Long): Long? = parents[id]

    /** From the top-level category down to [id] itself; empty if there's no such category. */
    fun pathOf(id: Long?): List<Category> =
        generateSequence(get(id)) { get(parents[it.id]) }.toList().asReversed()

    /** "Bank › Fineco", or null if there's no such category. */
    fun pathName(id: Long?): String? = pathOf(id).joinToString(" › ") { it.name }.ifEmpty { null }

    fun pathNames(): Map<Long, String> = categories.associate { it.id to pathName(it.id)!! }

    /** [id] and everything below it. */
    fun withDescendants(id: Long): Set<Long> {
        val found = linkedSetOf(id)
        val toVisit = ArrayDeque(listOf(id))
        while (toVisit.isNotEmpty()) {
            for (child in childrenOf(toVisit.removeFirst())) if (found.add(child.id)) toVisit += child.id
        }
        return found
    }

    /** The category directly inside [parentId] called [name], other than [except]. */
    fun findIn(parentId: Long?, name: String, except: Long? = null): Category? =
        childrenOf(parentId).firstOrNull { it.id != except && sameName(it.name, name) }

    /**
     * Whether [id] can be called [name] where it is. Keeping its name is always fine: older versions
     * allowed "Università" next to "UNIVERSITÀ", and both must stay editable.
     */
    fun canRename(id: Long, name: String): Boolean =
        name == get(id)?.name || findIn(parentIdOf(id), name, except = id) == null

    /** The tree as a list with each category's depth, showing only what's in the [expanded] ones. */
    fun visible(expanded: Set<Long>): List<Pair<Category, Int>> = buildList {
        fun addLevel(parentId: Long?, depth: Int) {
            for (category in childrenOf(parentId)) {
                add(category to depth)
                if (category.id in expanded) addLevel(category.id, depth + 1)
            }
        }
        addLevel(null, 0)
    }

    private fun validParent(category: Category): Long? {
        val seen = mutableSetOf<Long>()
        var above = category.parentId?.let(byId::get)
        while (above != null && seen.add(above.id)) {
            if (above.id == category.id) return null
            above = above.parentId?.let(byId::get)
        }
        return category.parentId?.takeIf { it in byId }
    }

    companion object {
        /** Whether two categories in the same place count as the same name: "Università" and "UNIVERSITÀ" do. */
        fun sameName(a: String, b: String): Boolean = nameKey(a) == nameKey(b)

        /** Unlike SQLite's NOCASE, this also ignores the case of accented letters. */
        fun nameKey(name: String): String = Normalizer.normalize(name.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
    }
}
