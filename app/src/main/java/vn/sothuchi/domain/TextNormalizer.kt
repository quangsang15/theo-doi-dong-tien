package vn.sothuchi.domain

import java.text.Normalizer

/**
 * Diacritic-insensitive text helpers for matching Vietnamese notification keywords.
 */
object TextNormalizer {
    private val COMBINING_MARKS = Regex("\\p{M}+")

    fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val noMarks = COMBINING_MARKS.replace(decomposed, "")
        return noMarks
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase()
    }
}
