package vn.sothuchi.domain

sealed interface NoteNormalization {
    data class Accepted(val note: String?) : NoteNormalization
    data class Rejected(val reason: RejectionReason) : NoteNormalization

    enum class RejectionReason {
        TOO_LONG,
        INVALID_CHARACTER,
    }
}

/**
 * Normalizes a user-authored one-line note: line breaks/tabs/whitespace collapse to single
 * spaces, surrounding whitespace is trimmed, blank becomes null, max 120 characters, control
 * characters are rejected.
 */
object NoteNormalizer {
    const val MAX_LENGTH = 120
    private val MULTIPLE_SPACES = Regex(" +")

    fun normalize(raw: String?): NoteNormalization {
        if (raw == null) return NoteNormalization.Accepted(null)
        val singleLine = buildString {
            for (char in raw) {
                when {
                    char == '\r' || char == '\n' || char == '\t' || char.isWhitespace() -> append(' ')
                    char.isISOControl() -> {
                        return NoteNormalization.Rejected(NoteNormalization.RejectionReason.INVALID_CHARACTER)
                    }
                    else -> append(char)
                }
            }
        }.trim().replace(MULTIPLE_SPACES, " ")
        if (singleLine.isEmpty()) return NoteNormalization.Accepted(null)
        if (singleLine.length > MAX_LENGTH) {
            return NoteNormalization.Rejected(NoteNormalization.RejectionReason.TOO_LONG)
        }
        return NoteNormalization.Accepted(singleLine)
    }
}
