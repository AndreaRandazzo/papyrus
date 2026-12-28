package io.github.andrearandazzo.papyrus.bulk

import io.github.andrearandazzo.papyrus.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPlanTest {
    private val pdf = "application/pdf"

    // Documenti Giulia: Banca (Fineco, Unicredit), Casa (Bollette (2025)), one loose file.
    private val folders = listOf(
        ImportFolder(0, "Documenti Giulia", null),
        ImportFolder(1, "banca", 0), ImportFolder(2, "Fineco", 1), ImportFolder(3, "Unicredit", 1),
        ImportFolder(4, "Casa", 0), ImportFolder(5, "Bollette", 4), ImportFolder(6, "2025", 5),
    )
    private val existing = listOf(Category(1, "Banca"), Category(2, "Fineco", parentId = 1), Category(3, "Casa"))
    private val files = listOf(0, 2, 3, 3, 6).mapIndexed { i, folder -> file(i, "f$i.pdf", folder) }

    private fun file(id: Int, name: String, folder: Int? = null, hash: String? = null, inLibrary: String? = null, type: String = pdf) =
        ImportFile(id, "content://$id", name, type, 10, folder, contentHash = hash, inLibrary = inLibrary)

    private fun plan(folderChoices: Map<Int, FolderChoice> = emptyMap(), added: List<Category> = emptyList(), edits: Map<Int, FileEdit> = emptyMap()) =
        ImportPlan(ImportChoices(folders, files, folderChoices, added, edits), existing)

    private fun ImportPlan.place(folder: Int) = targetOf(folders[folder]).let { if (it.skipped) "skipped" else tree.pathName(it.categoryId) }

    @Test
    fun foldersBecomeCategoriesAndReuseExistingOnes() {
        val plan = plan()
        assertNull(plan.place(0))
        assertEquals(1L, plan.targetOf(folders[1]).categoryId)
        assertEquals(2L, plan.targetOf(folders[2]).categoryId)
        assertEquals("Banca › Unicredit", plan.place(3))
        assertEquals("Casa › Bollette › 2025", plan.place(6))
        assertEquals(3, plan.newCategoryCount) // Unicredit, Bollette, 2025
        assertEquals(5, plan.ready.size)
        assertEquals(mapOf(0 to 5, 1 to 3, 2 to 1, 3 to 2, 4 to 1, 5 to 1, 6 to 1), plan.fileCounts)
    }

    @Test
    fun theChosenFolderCanBeACategoryToo() {
        val plan = plan(mapOf(0 to FolderChoice.AsFolder))
        assertEquals("Documenti Giulia", plan.place(0))
        // Not the top-level Banca any more.
        assertEquals("Documenti Giulia › banca › Fineco", plan.place(2))
    }

    @Test
    fun choicesApplyToWhatIsInside() {
        val renamed = plan(mapOf(5 to FolderChoice.Named("Utenze", null)))
        assertEquals("Casa › Utenze › 2025", renamed.place(6))
        val merged = plan(mapOf(5 to FolderChoice.IntoParent))
        assertEquals("Casa", merged.place(5))
        assertEquals("Casa › 2025", merged.place(6))
        val moved = plan(mapOf(5 to FolderChoice.Into(2)))
        assertEquals("Banca › Fineco › 2025", moved.place(6))
        val none = plan(mapOf(5 to FolderChoice.Into(null)))
        assertEquals("2025", none.place(6))
    }

    @Test
    fun skippingAFolderLeavesOutWhatIsInsideUnlessChosen() {
        val plan = plan(mapOf(1 to FolderChoice.Skip, 2 to FolderChoice.Into(3)))
        assertEquals("skipped", plan.place(3))
        assertEquals("Casa", plan.place(2))
        assertEquals(listOf(0, 1, 4), plan.files.map { it.file.id })
    }

    @Test
    fun aFolderCanGoIntoAnotherFoldersNewCategory() {
        val unicredit = plan().plannedIdOf(folders[3])
        // Bollette comes later in the list; Fineco comes before.
        assertEquals("Banca › Unicredit", plan(mapOf(5 to FolderChoice.Into(unicredit))).place(5))
        val bollette = plan().plannedIdOf(folders[5])
        assertEquals("Casa › Bollette", plan(mapOf(2 to FolderChoice.Into(bollette))).place(2))
        // Its category is gone: back to the folder's own.
        val gone = plan(mapOf(2 to FolderChoice.Into(bollette), 5 to FolderChoice.Skip))
        assertEquals("Banca › Fineco", gone.place(2))
    }

    @Test
    fun goingAroundInCirclesEndsWell() {
        val p = plan()
        val circle = plan(
            mapOf(3 to FolderChoice.Into(p.plannedIdOf(folders[5])), 5 to FolderChoice.Into(p.plannedIdOf(folders[3]))),
        )
        assertEquals(5, circle.files.size)
        assertTrue(circle.files.all { it.categoryId == null || circle.tree[it.categoryId] != null })
        // A folder into its own sub-folder.
        val inside = plan(mapOf(5 to FolderChoice.Into(p.plannedIdOf(folders[6]))))
        assertTrue(inside.files.all { it.categoryId == null || inside.tree[it.categoryId] != null })
    }

    @Test
    fun categoriesMadeInThePickerArePlannedToo() {
        val id = ImportPlan.FIRST_ADDED_ID
        val inUnicredit = Category(id, "Carte", parentId = plan().plannedIdOf(folders[3]))
        val plan = plan(added = listOf(inUnicredit), edits = mapOf(0 to FileEdit(moved = true, categoryId = id)))
        assertEquals("Banca › Unicredit › Carte", plan.tree.pathName(plan.files[0].categoryId))
        assertEquals(4, plan.newCategoryCount)
        // Not counted when nothing goes in it.
        assertEquals(3, plan(added = listOf(inUnicredit)).newCategoryCount)
    }

    @Test
    fun filesMovedToACategoryThatIsGoneFollowTheirFolder() {
        val plan = plan(edits = mapOf(4 to FileEdit(moved = true, categoryId = 99), 1 to FileEdit(moved = true, categoryId = null)))
        assertEquals("Casa › Bollette › 2025", plan.tree.pathName(plan.files[4].categoryId))
        assertNull(plan.files[1].categoryId)
    }

    private fun loose(vararg files: ImportFile, edits: Map<Int, FileEdit> = emptyMap(), categoryId: Long? = null) =
        ImportPlan(ImportChoices(files = files.toList(), edits = edits, looseCategoryId = categoryId), existing)

    @Test
    fun duplicatesAndOtherTypesAreLeftOut() {
        val files = arrayOf(
            file(0, "a.pdf", hash = "x"), file(1, "b.pdf", hash = "x"),
            file(2, "c.pdf", hash = "y", inLibrary = "Contratto"), file(3, "d.mp3", type = "audio/mpeg"),
        )
        val plan = loose(*files)
        assertEquals(listOf(0), plan.ready.map { it.file.id })
        assertEquals("a.pdf", plan.files[1].sameAs)
        // Leaving out the first copy brings the second one in; the user can also take both.
        assertEquals(listOf(1), loose(*files, edits = mapOf(0 to FileEdit(included = false))).ready.map { it.file.id })
        assertEquals(listOf(0, 1, 2), loose(*files, edits = mapOf(1 to FileEdit(included = true), 2 to FileEdit(included = true), 3 to FileEdit(included = true))).ready.map { it.file.id })
    }

    @Test
    fun aCopyInASkippedFolderDoesNotHideTheOther() {
        val both = listOf(file(0, "a.pdf", 2, hash = "x"), file(1, "b.pdf", 5, hash = "x"))
        val plan = ImportPlan(ImportChoices(folders, both, mapOf(1 to FolderChoice.Skip)), existing)
        assertEquals(listOf(1), plan.ready.map { it.file.id })
    }

    @Test
    fun suggestsFromTheFileName() {
        val categories = listOf(
            Category(1, "Banca"), Category(2, "Fineco", parentId = 1),
            Category(3, "Casa"), Category(4, "Bollette", parentId = 3), Category(5, "2025", parentId = 4), Category(6, "2026", parentId = 4),
            Category(7, "Assicurazione", parentId = 3), Category(8, "Auto"), Category(9, "Assicurazione", parentId = 8),
        )
        val suggest = CategorySuggester(io.github.andrearandazzo.papyrus.data.CategoryTree(categories))
        assertEquals(2L, suggest.forName("estratto_fineco_03.pdf"))
        assertEquals(6L, suggest.forName("bolletta_luce_2026_01.pdf"))
        assertEquals(4L, suggest.forName("Bolletta gas.pdf"))
        assertEquals(9L, suggest.forName("AssicurazioneAuto.pdf".replace("eA", "e A")))
        assertNull(suggest.forName("assicurazione.pdf")) // two of them
        assertNull(suggest.forName("IMG_2026_01.jpg"))
        assertNull(suggest.forName("ricevuta.jpg"))
    }

    @Test
    fun suggestsOnlyForFilesWithoutACategory() {
        assertEquals(mapOf(0 to 2L), loose(file(0, "fineco.pdf"), file(1, "x.pdf")).suggestions)
        assertTrue(loose(file(0, "fineco.pdf"), categoryId = 3).suggestions.isEmpty())
        assertTrue(loose(file(0, "fineco.pdf"), edits = mapOf(0 to FileEdit(moved = true))).suggestions.isEmpty())
    }

    @Test
    fun titles() {
        assertEquals("Ricevuta parcheggio", ImportPlan.titleOf("ricevuta__parcheggio.jpg"))
        assertEquals("Contratto v1.2", ImportPlan.titleOf("Contratto v1.2.pdf"))
        assertEquals("_.pdf", ImportPlan.titleOf("_.pdf"))
        assertFalse(ImportPlan.titleOf("x").isEmpty())
    }

    @Test
    fun filesFollowACategoryThatJoinsAnotherWithTheSameName() {
        val id = ImportPlan.FIRST_ADDED_ID
        val moved = mapOf(1 to FileEdit(moved = true, categoryId = id))
        // "Utenze" made in the picker, then a folder is renamed to the same.
        val plan = plan(mapOf(6 to FolderChoice.Into(null), 4 to FolderChoice.Named("utenze", null)), listOf(Category(id, "Utenze")), moved)
        assertEquals("utenze", plan.tree.pathName(plan.files[1].categoryId))
        // Or made for real meanwhile.
        val real = ImportPlan(ImportChoices(folders, files, added = listOf(Category(id, "Utenze")), edits = moved), existing + Category(9, "Utenze"))
        assertEquals(9L, real.files[1].categoryId)
        // The same for the category of a folder.
        val unicredit = plan().plannedIdOf(folders[3])
        val joined = ImportPlan(ImportChoices(folders, files, edits = mapOf(0 to FileEdit(moved = true, categoryId = unicredit))), existing + Category(9, "Unicredit", parentId = 1))
        assertEquals(9L, joined.files[0].categoryId)
    }

    @Test
    fun onlyOriginalsWithACopyInPapyrusCanBeDeleted() {
        val planned = loose(*Array(4) { file(it, "$it.pdf").copy(canDelete = it != 3) }).files.associateBy { it.file.id }
        val outcome = ImportOutcome(planned = planned, imported = (0..3).associateWith { ImportedCopy(it + 10L, "copy$it") })
        fun document(id: Long, fileName: String) =
            io.github.andrearandazzo.papyrus.data.Document(id = id, title = "", fileName = fileName, mimeType = pdf, sizeBytes = 1, importedAt = 0)
        // 1 was deleted from Papyrus, 2 had its file replaced, 3 can't be deleted by its app.
        val now = listOf(document(10, "copy0"), document(12, "other"), document(13, "copy3"))
        assertEquals(listOf("content://0"), outcome.deletableOriginals(now))
        assertTrue(outcome.copy(originalsDeleted = 1 to 0).deletableOriginals(now).isEmpty())
    }
}
