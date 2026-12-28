package io.github.andrearandazzo.papyrus.bulk

import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.DocumentFilter

/**
 * Guesses a category from a file's name: "bolletta_luce_2026_01.pdf" → Casa › Bollette › 2026.
 * Says nothing rather than guess between two equally good ones.
 */
class CategorySuggester(tree: CategoryTree) {
    /** A category's path, as the words of each name; the category itself is last. */
    private val paths: List<Pair<Category, List<List<String>>>> =
        tree.categories.map { category -> category to tree.pathOf(category.id).map { words(it.name) } }

    fun forName(fileName: String): Long? {
        val inFile = words(fileName.substringBeforeLast('.'))
        fun matches(name: List<String>) = name.isNotEmpty() && name.all { word -> inFile.any { similar(it, word) } }
        val scores = paths.mapNotNull { (category, path) ->
            if (!matches(path.last())) return@mapNotNull null
            val matched = path.filter(::matches)
            // "2026" or "TV" alone could be anything: something above it must be in the name too.
            if (matched.none { name -> name.any { it.length >= 3 && !it.first().isDigit() } }) return@mapNotNull null
            category.id to matched.sumOf { name -> name.sumOf { it.length } }
        }
        val best = scores.maxOfOrNull { it.second } ?: return null
        return scores.filter { it.second == best }.singleOrNull()?.first
    }

    private companion object {
        val WORDS = Regex("\\p{L}+|\\p{N}+")

        fun words(text: String): List<String> = WORDS.findAll(DocumentFilter.searchable(text)).map { it.value }.toList()

        /** Also singular and plural: "bolletta" and "bollette", "bill" and "bills". */
        fun similar(a: String, b: String) = a == b || stem(a) == stem(b) || stem(a) == b || a == stem(b)

        fun stem(word: String) = if (word.length >= 5 && word.last() in "aeios") word.dropLast(1) else word
    }
}
