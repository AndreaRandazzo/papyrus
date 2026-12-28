package io.github.andrearandazzo.papyrus.data

import io.github.andrearandazzo.papyrus.data.ClashChoice.Merge
import io.github.andrearandazzo.papyrus.data.ClashChoice.Rename
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryTreeTest {
    private val bank = Category(1, "Banca")
    private val fineco = Category(2, "Fineco", parentId = 1)
    private val cards = Category(3, "Carte", parentId = 2)
    private val insurance = Category(4, "Assicurazione", parentId = 1)
    private val topInsurance = Category(5, "assicurazione", icon = "insurance")
    private val tree = CategoryTree(listOf(bank, fineco, cards, insurance, topInsurance))

    @Test
    fun walksTheTree() {
        assertEquals(listOf(bank, topInsurance), tree.childrenOf(null))
        assertEquals(listOf(bank, fineco, cards), tree.pathOf(3))
        assertEquals(setOf(1L, 2L, 3L, 4L), tree.withDescendants(1))
        assertEquals(emptyList<Category>(), tree.pathOf(99))
    }

    @Test
    fun oddDataStaysVisibleAtTheTop() {
        val odd = CategoryTree(
            listOf(
                Category(1, "Orphan", parentId = 99),
                Category(2, "A", parentId = 3),
                Category(3, "B", parentId = 2),
                Category(4, "Below the loop", parentId = 2),
                Category(5, "Itself", parentId = 5),
            ),
        )
        assertEquals(setOf(1L, 2L, 3L, 5L), odd.childrenOf(null).map { it.id }.toSet())
        assertEquals(listOf(2L, 4L), odd.pathOf(4).map { it.id })
    }

    @Test
    fun namesIgnoreCaseAndAccentedLettersToo() {
        assertTrue(CategoryTree.sameName("Università", " UNIVERSITÀ "))
        assertFalse(CategoryTree.sameName("Università", "Universita"))
    }

    @Test
    fun deletingMovesEverythingUp() {
        val change = CategoryChange.delete(tree, 2)!!
        assertEquals(listOf(cards.copy(parentId = 1)), change.updated)
        assertEquals(listOf(fineco), change.removed)
        assertEquals(mapOf<Long, Long?>(2L to 1L), change.documentMoves)
    }

    @Test
    fun deletingATopLevelCategoryAsksAboutTheClash() {
        assertEquals(listOf(NameClash(insurance, topInsurance)), CategoryChange.clashesOnDelete(tree, 1))
        assertNull(CategoryChange.delete(tree, 1))
    }

    @Test
    fun mergingKeepsTheOneAlreadyThere() {
        val change = CategoryChange.delete(tree, 1, mapOf(4L to Merge))!!
        assertEquals(listOf(fineco.copy(parentId = null)), change.updated)
        assertEquals(listOf(bank, insurance), change.removed)
        assertEquals(mapOf(1L to null, 4L to 5L), change.documentMoves)
    }

    @Test
    fun renamingKeepsBoth() {
        val change = CategoryChange.delete(tree, 1, mapOf(4L to Rename(" Assicurazione Banca ")))!!
        assertEquals(
            listOf(fineco.copy(parentId = null), insurance.copy(name = "Assicurazione Banca", parentId = null)),
            change.updated,
        )
        assertEquals(listOf(bank), change.removed)
    }

    @Test
    fun newNamesMustBeFree() {
        // Taken by what's there, by another one moving up, or blank.
        for (name in listOf("ASSICURAZIONE", "fineco", "  ")) {
            assertNull(name, CategoryChange.delete(tree, 1, mapOf(4L to Rename(name))))
        }
        // The deleted category's own name becomes free.
        assertEquals("Banca", CategoryChange.delete(tree, 1, mapOf(4L to Rename("Banca")))!!.updated.last().name)
        assertEquals(
            setOf(4L),
            CategoryChange.badNames(tree, tree.childrenOf(1), null, mapOf(4L to Rename("Fineco")), leaving = 1),
        )
    }

    @Test
    fun childNamedLikeItsDeletedParentIsNoClash() {
        val same = CategoryTree(listOf(bank, Category(2, "banca", parentId = 1)))
        assertEquals(emptyList<NameClash>(), CategoryChange.clashesOnDelete(same, 1))
        assertEquals(listOf(Category(2, "banca")), CategoryChange.delete(same, 1)!!.updated)
    }

    @Test
    fun mergingGoesAllTheWayDown() {
        val deep = CategoryTree(
            listOf(
                Category(1, "Banca"),
                Category(2, "Casa", parentId = 1),
                Category(3, "Bollette", parentId = 2),
                Category(4, "Luce", parentId = 3),
                Category(5, "casa"),
                Category(6, "BOLLETTE", parentId = 5),
            ),
        )
        val change = CategoryChange.move(deep, 2, null, mapOf(2L to Merge))!!
        assertEquals(listOf(Category(4, "Luce", parentId = 6)), change.updated)
        assertEquals(listOf(2L, 3L), change.removed.map { it.id })
        assertEquals(mapOf<Long, Long?>(2L to 5L, 3L to 6L), change.documentMoves)
    }

    @Test
    fun movingNeverGoesInsideItself() {
        assertNull(CategoryChange.move(tree, 1, 3))
        assertNull(CategoryChange.move(tree, 1, 1))
        assertNull(CategoryChange.move(tree, 1, 99))
        assertEquals(listOf(cards.copy(parentId = 5)), CategoryChange.move(tree, 3, 5)!!.updated)
    }

    @Test
    fun mergingIntoAnAncestorLosesNothing() {
        // The inner "Casa" moves to the top, where the outer one, which contains it, already is.
        val nested = CategoryTree(
            listOf(Category(1, "Casa"), Category(2, "Vecchia", parentId = 1), Category(3, "casa", parentId = 2), Category(4, "vecchia", parentId = 3)),
        )
        val change = CategoryChange.move(nested, 3, null, mapOf(3L to Merge))!!
        assertEquals(emptyList<Category>(), change.updated)
        assertEquals(mapOf<Long, Long?>(3L to 1L, 4L to 2L), change.documentMoves)
    }

    @Test
    fun twinsFromOlderVersionsStayEditable() {
        val twins = CategoryTree(listOf(Category(1, "Università"), Category(2, "UNIVERSITÀ"), Category(3, "Casa")))
        assertTrue(twins.canRename(1, "Università"))
        assertFalse(twins.canRename(3, "università"))
        assertFalse(twins.canRename(1, "casa"))
    }

    @Test
    fun listsOnlyOpenBranches() {
        assertEquals(listOf(1L to 0, 5L to 0), tree.visible(emptySet()).map { (c, depth) -> c.id to depth })
        // Fineco (2) is open too, but it's inside a closed one in the second case.
        assertEquals(
            listOf(1L to 0, 2L to 1, 3L to 2, 4L to 1, 5L to 0),
            tree.visible(setOf(1L, 2L)).map { (c, depth) -> c.id to depth },
        )
        assertEquals(listOf(1L to 0, 5L to 0), tree.visible(setOf(2L)).map { (c, depth) -> c.id to depth })
    }
}
