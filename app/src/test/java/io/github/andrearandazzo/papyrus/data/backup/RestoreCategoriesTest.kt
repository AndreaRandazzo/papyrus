package io.github.andrearandazzo.papyrus.data.backup

import io.github.andrearandazzo.papyrus.data.Category
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RestoreCategoriesTest {
    private val inserted = mutableListOf<Category>()

    private fun restore(backup: List<BackupCategory>, existing: List<Category> = emptyList()) = runBlocking {
        restoreCategories(backup, existing) { category ->
            inserted += category
            100L + inserted.size
        }
    }

    @Test
    fun treeSurvivesTheBackupFile() {
        val saved = listOf(Category(1, "Carte", parentId = 2), Category(2, "Fineco", parentId = 3), Category(3, "Banca"))
        val ids = restore(BackupFormat.parse(BackupFormat.toJson(saved, emptyList(), 0)).categories)
        // Parents first, whatever the order in the file.
        assertEquals(
            listOf(Category(name = "Banca"), Category(name = "Fineco", parentId = 101), Category(name = "Carte", parentId = 102)),
            inserted,
        )
        assertEquals(mapOf(3L to 101L, 2L to 102L, 1L to 103L), ids)
    }

    @Test
    fun sameNameMatchesOnlyInTheSamePlace() {
        val here = listOf(Category(1, "Casa"), Category(2, "Assicurazione", parentId = 1), Category(3, "Auto"))
        val ids = restore(
            listOf(
                BackupCategory(7, "casa"),
                BackupCategory(8, "assicurazione", parentId = 7),
                BackupCategory(9, "Auto"),
                BackupCategory(10, "Assicurazione", parentId = 9),
            ),
            here,
        )
        assertEquals(mapOf(7L to 1L, 8L to 2L, 9L to 3L, 10L to 101L), ids)
        assertEquals(listOf(Category(name = "Assicurazione", parentId = 3)), inserted)
    }

    @Test
    fun startersMatchByKeyAndTheirContentsFollow() {
        val here = listOf(Category(1, "Salute", starterKey = "health"))
        val ids = restore(
            listOf(BackupCategory(5, "Health", starterKey = "health"), BackupCategory(6, "Visite", parentId = 5)),
            here,
        )
        assertEquals(mapOf(5L to 1L, 6L to 101L), ids)
        assertEquals(1L, inserted.single().parentId)
    }

    @Test
    fun oldBackupsHaveNoParents() {
        val old = """{"format":1,"categories":[{"id":1,"name":"Dog"}],"documents":[]}"""
        assertEquals(null, BackupFormat.parse(old).categories.single().parentId)
    }

    @Test
    fun damagedParentsBecomeTopLevel() {
        val ids = restore(
            listOf(BackupCategory(1, "A", parentId = 2), BackupCategory(2, "B", parentId = 1), BackupCategory(3, "C", parentId = 99)),
        )
        assertEquals(3, ids.size)
        assertEquals(listOf(null, null, null), inserted.map { it.parentId })
    }

    @Test
    fun oldBackupsFindCategoriesMovedSince() {
        val old = BackupFormat.parse(
            """{"format":1,"categories":[{"id":1,"name":"Fineco"},{"id":2,"name":"Carte"}],"documents":[]}""",
        ).categories
        val here = listOf(
            Category(1, "Banca"), Category(2, "Fineco", parentId = 1),
            // Two "Carte": no way to know which, so it gets its own.
            Category(3, "Carte", parentId = 1), Category(4, "Carte", parentId = 2),
        )
        assertEquals(mapOf(1L to 2L, 2L to 101L), restore(old, here))
    }

    @Test
    fun newBackupsNeverGuessThePlace() {
        val saved = listOf(Category(1, "Casa"), Category(2, "Assicurazione", parentId = 1))
        val here = listOf(Category(1, "Casa"), Category(2, "Auto"), Category(3, "Assicurazione", parentId = 2))
        val ids = restore(BackupFormat.parse(BackupFormat.toJson(saved, emptyList(), 0)).categories, here)
        assertEquals(mapOf(1L to 1L, 2L to 101L), ids)
    }

    @Test
    fun versionsWithoutSubCategoriesDontMixSameNames() {
        // They read only "name", and join equal ones.
        val saved = listOf(
            Category(1, "Banca A"), Category(2, "Carte", parentId = 1), Category(3, "Banca B"), Category(4, "Carte", parentId = 3),
        )
        val json = org.json.JSONObject(BackupFormat.toJson(saved, emptyList(), 0)).getJSONArray("categories")
        assertEquals(
            listOf("Banca A", "Banca A › Carte", "Banca B", "Banca B › Carte"),
            (0 until json.length()).map { json.getJSONObject(it).getString("name") },
        )
    }
}
