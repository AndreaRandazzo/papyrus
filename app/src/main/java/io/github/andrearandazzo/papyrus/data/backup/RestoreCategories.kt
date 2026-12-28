package io.github.andrearandazzo.papyrus.data.backup

import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree

/**
 * Maps each backup category id to a category on this phone: the same starter (so a backup's
 * "Health" lands in an Italian phone's "Salute"), else one with the same name in the same place,
 * else, for backups that don't say the place, the only one with that name (the user may have moved
 * it into another category since), else a new one, made with [insert] (which returns its id).
 */
internal suspend fun restoreCategories(
    backup: List<BackupCategory>,
    existing: List<Category>,
    insert: suspend (Category) -> Long,
): Map<Long, Long> {
    val here = CategoryTree(existing)
    val byStarter = existing.filter { it.starterKey != null }.associate { it.starterKey!! to it.id }.toMutableMap()
    val byPlace = existing.associate { (here.parentIdOf(it.id) to CategoryTree.nameKey(it.name)) to it.id }.toMutableMap()

    val byName = existing.groupBy { CategoryTree.nameKey(it.name) }

    val named = backup.filter { it.name.isNotEmpty() }
    // The tree also makes sense of a damaged backup: unknown parents, or categories inside each other.
    val there = CategoryTree(named.map { Category(id = it.id, name = it.name, parentId = it.parentId) })
    val result = mutableMapOf<Long, Long>()
    // Parents before what's inside them: a category's place is its parent's new id.
    for (category in named.sortedBy { there.pathOf(it.id).size }) {
        val parentId = there.parentIdOf(category.id)?.let(result::getValue)
        val key = category.starterKey
        val name = CategoryTree.nameKey(category.name)
        result[category.id] = key?.let(byStarter::get)
            ?: byPlace[parentId to name]
            ?: byName[name]?.singleOrNull()?.id?.takeIf { !category.placeKnown }
            ?: byPlace.getOrPut(parentId to name) {
                // A new starter keeps its key; the next screen to open renames it to the app's language.
                insert(Category(name = category.name, icon = category.icon, starterKey = key, parentId = parentId))
                    .also { id -> key?.let { byStarter[it] = id } }
            }
    }
    return result
}
