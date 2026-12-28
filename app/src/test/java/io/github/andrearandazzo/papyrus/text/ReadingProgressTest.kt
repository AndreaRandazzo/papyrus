package io.github.andrearandazzo.papyrus.text

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingProgressTest {
    /** The progress after each count of unread documents, as "done/total" ("-" for none). */
    private fun progress(vararg unread: Int): List<String> =
        unread.toList().runningFold(null, ReadingProgress::next).drop(1).map { p -> p?.let { "${it.done}/${it.total}" } ?: "-" }

    @Test
    fun countsUpAsDocumentsAreRead() {
        assertEquals(listOf("0/3", "1/3", "2/3", "-"), progress(3, 2, 1, 0))
        // Several read between two updates.
        assertEquals(listOf("0/40", "12/40"), progress(40, 28))
    }

    @Test
    fun documentsAddedMeanwhileRaiseTheTotal() {
        assertEquals(listOf("0/3", "2/3", "2/7", "3/7"), progress(3, 1, 5, 4))
    }

    @Test
    fun everyRoundStartsAnew() {
        assertEquals(listOf("-", "0/2", "-", "0/5"), progress(0, 2, 0, 5))
    }
}
