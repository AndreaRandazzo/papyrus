package io.github.andrearandazzo.papyrus.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/** [text] with each of [ranges] (see DocumentFilter.matches) in [style]. */
fun highlighted(text: String, ranges: List<IntRange>, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    ranges.forEach { addStyle(style, it.first, it.last + 1) }
}
