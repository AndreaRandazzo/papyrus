package io.github.andrearandazzo.papyrus.data

import java.text.Collator
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** What documents are sorted by. [ascendingFirst] is the direction picked when the field is chosen. */
enum class SortField(val ascendingFirst: Boolean) {
    /** Import date: newest first. */
    ADDED(false),
    /** Title: A–Z. */
    TITLE(true),
    /** Expiry date: soonest first. Documents without one always go last. */
    EXPIRY(true),
}

data class SortOrder(val field: SortField = SortField.ADDED, val ascending: Boolean = field.ascendingFirst) {
    /** The same field in the other direction. */
    fun reversed() = copy(ascending = !ascending)

    companion object {
        val DEFAULT = SortOrder()
    }
}

/**
 * What the user is looking for. Pure Kotlin, so the rules are easy to unit test.
 */
data class DocumentFilter(
    /** Words to find in the title, note, category name or the text inside. Case and accents are ignored. */
    val query: String = "",
    /** null means every category; [NO_CATEGORY] means documents without one. */
    val categoryId: Long? = null,
    /** Whether [categoryId] also covers the categories below it. */
    val includeBelow: Boolean = true,
    /** Empty means every type. */
    val kinds: Set<DocumentKind> = emptySet(),
    /** Import day range, both ends included; null means open-ended. */
    val addedFrom: LocalDate? = null,
    val addedTo: LocalDate? = null,
    val sort: SortOrder = SortOrder.DEFAULT,
) {
    /** How many filters are set in the filters panel (search and category are shown elsewhere). */
    val panelFilterCount: Int
        get() = (if (kinds.isNotEmpty()) 1 else 0) + (if (addedFrom != null || addedTo != null) 1 else 0)

    val isFiltering: Boolean
        get() = query.isNotBlank() || categoryId != null || panelFilterCount > 0

    /** [contents] is the text inside each document, by id, already passed through [searchable]. */
    fun apply(
        documents: List<Document>,
        categories: List<Category>,
        zone: ZoneId = ZoneId.systemDefault(),
        contents: Map<Long, String> = emptyMap(),
    ): List<Document> {
        val tree = CategoryTree(categories)
        // The whole path: searching "bank" also finds what's in Bank › Fineco.
        val categoryNames = categories.associate { category ->
            category.id to tree.pathOf(category.id).joinToString(" ") { it.name }
        }
        val wantedCategories = when {
            categoryId == null || categoryId == NO_CATEGORY -> emptySet()
            includeBelow -> tree.withDescendants(categoryId)
            else -> setOf(categoryId)
        }
        val terms = normalize(query).split(WHITESPACE).filter { it.isNotEmpty() }

        return documents
            .filter { document ->
                isInCategory(document, wantedCategories) &&
                    (kinds.isEmpty() || document.kind in kinds) &&
                    isAddedInRange(document, zone) &&
                    matchesAll(document, categoryNames[document.categoryId], contents[document.id], terms)
            }
            .sortedWith(comparator())
    }

    private fun isInCategory(document: Document, wanted: Set<Long>): Boolean = when (categoryId) {
        null -> true
        NO_CATEGORY -> document.categoryId == null
        else -> document.categoryId in wanted
    }

    private fun isAddedInRange(document: Document, zone: ZoneId): Boolean {
        if (addedFrom == null && addedTo == null) return true
        val day = Instant.ofEpochMilli(document.importedAt).atZone(zone).toLocalDate()
        return (addedFrom == null || !day.isBefore(addedFrom)) && (addedTo == null || !day.isAfter(addedTo))
    }

    /** Every search word must appear somewhere, in any order: in the details or the text inside. */
    private fun matchesAll(document: Document, categoryName: String?, content: String?, terms: List<String>): Boolean {
        if (terms.isEmpty()) return true
        val details = normalize(listOfNotNull(document.title, document.note, categoryName).joinToString(" "))
        return terms.all { it in details || (content != null && it in content) }
    }

    /**
     * A short piece of [text] around the first search word, to show what's written inside a
     * document: "…Codice cliente: 4815162342…". Null if no word is in the text.
     *
     * [searchable] is the same text already passed through [Companion.searchable], if at hand: it
     * makes this fast enough to run for every result on every keystroke.
     */
    fun snippet(text: String, radius: Int = 40, searchable: String? = null): String? {
        val at = if (searchable != null && searchable.length == text.length) {
            // Same length: each letter is at the same place in both.
            normalize(query).split(WHITESPACE).filter { it.isNotEmpty() }
                .map { searchable.indexOf(it) }.filter { it >= 0 }.minOrNull()
        } else {
            matches(text, query).firstOrNull()?.first
        } ?: return null
        // About [radius] letters on each side, without cutting words in half.
        var start = (at - radius).coerceAtLeast(0)
        if (start > 0) start = text.indexOf(' ', start).let { if (it in start until at) it + 1 else at }
        var end = (at + radius).coerceAtMost(text.length)
        if (end < text.length) end = text.lastIndexOf(' ', end).let { if (it > at) it else end }
        val piece = text.substring(start, end).replace(WHITESPACE, " ").trim()
        return (if (start > 0) "…" else "") + piece + (if (end < text.length) "…" else "")
    }

    private fun comparator(): Comparator<Document> {
        fun <T> directed(order: Comparator<T>) = if (sort.ascending) order else order.reversed()
        val newestFirst = compareByDescending<Document> { it.importedAt }
        return when (sort.field) {
            SortField.ADDED -> directed(compareBy { it.importedAt })
            SortField.TITLE -> compareBy(directed(Collator.getInstance())) { it: Document -> it.title }
                .then(newestFirst)
            // Documents without an expiry date go last in both directions.
            SortField.EXPIRY -> compareBy<Document, Long?>(nullsLast(directed(naturalOrder()))) { it.expiresAt }
                .then(newestFirst)
        }
    }

    companion object {
        /** [categoryId] for documents without a category. Database ids start at 1, so it never clashes. */
        const val NO_CATEGORY = -1L

        private val WHITESPACE = Regex("\\s+")
        private val COMBINING_MARKS = Regex("\\p{Mn}+")

        /** The form [apply] expects for the text inside documents; done once, not on every search. */
        fun searchable(text: String): String = normalize(text)

        /**
         * Where the words of [query] are in [text], in order and without overlaps, to highlight them.
         * Same rules as the search: case and accents are ignored, and part of a word counts.
         */
        fun matches(text: String, query: String): List<IntRange> {
            val terms = normalize(query).split(WHITESPACE).filter { it.isNotEmpty() }.distinct()
            if (terms.isEmpty()) return emptyList()
            // Normalize letter by letter, remembering where each normalized letter came from.
            val normalized = StringBuilder(text.length)
            val origin = ArrayList<Int>(text.length)
            text.forEachIndexed { i, c ->
                if (c.code < 128) {
                    normalized.append(c.lowercaseChar())
                    origin.add(i)
                } else {
                    normalize(c.toString()).forEach { normalized.append(it); origin.add(i) }
                }
            }
            val found = terms.flatMap { term ->
                generateSequence(normalized.indexOf(term).takeIf { it >= 0 }) { previous ->
                    normalized.indexOf(term, previous + term.length).takeIf { it >= 0 }
                }.map { origin[it]..origin[it + term.length - 1] }
            }.sortedBy { it.first }
            // "banca bancario" finds overlapping pieces: join them.
            return found.fold(mutableListOf()) { joined, range ->
                val last = joined.lastOrNull()
                if (last != null && range.first <= last.last) {
                    joined[joined.lastIndex] = last.first..maxOf(last.last, range.last)
                } else {
                    joined += range
                }
                joined
            }
        }

        /** "Città" and "citta" both become "citta". */
        private fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(COMBINING_MARKS, "")
    }
}
