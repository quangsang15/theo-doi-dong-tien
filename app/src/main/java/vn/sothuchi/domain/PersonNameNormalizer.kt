package vn.sothuchi.domain

import java.text.Normalizer

sealed interface PersonNameNormalization {
    data class Accepted(val name: String) : PersonNameNormalization
    data class Rejected(val reason: RejectionReason) : PersonNameNormalization

    enum class RejectionReason {
        EMPTY,
        TOO_LONG,
        INVALID_CHARACTER,
    }
}

/**
 * Normalizes a user-entered person name: Unicode NFC first, then whitespace/tabs/newlines
 * collapse to a single space, trim, reject blank, reject remaining ISO control characters and
 * limit length to 80 characters. The result is the unique key used by `persons.name`.
 */
object PersonNameNormalizer {
    const val MAX_LENGTH = 80
    private val MULTIPLE_SPACES = Regex(" +")

    fun normalize(raw: String?): PersonNameNormalization {
        if (raw == null) return PersonNameNormalization.Rejected(PersonNameNormalization.RejectionReason.EMPTY)
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val singleLine = buildString {
            for (char in nfc) {
                when {
                    char == '\r' || char == '\n' || char == '\t' || char.isWhitespace() -> append(' ')
                    char.isISOControl() -> {
                        return PersonNameNormalization.Rejected(
                            PersonNameNormalization.RejectionReason.INVALID_CHARACTER,
                        )
                    }
                    else -> append(char)
                }
            }
        }.trim().replace(MULTIPLE_SPACES, " ")
        if (singleLine.isEmpty()) {
            return PersonNameNormalization.Rejected(PersonNameNormalization.RejectionReason.EMPTY)
        }
        if (singleLine.length > MAX_LENGTH) {
            return PersonNameNormalization.Rejected(PersonNameNormalization.RejectionReason.TOO_LONG)
        }
        return PersonNameNormalization.Accepted(singleLine)
    }
}
