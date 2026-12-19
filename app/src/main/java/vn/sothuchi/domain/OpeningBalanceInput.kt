package vn.sothuchi.domain

sealed interface OpeningBalanceParseResult {
    data class Valid(val valueVnd: Long) : OpeningBalanceParseResult
    data object Invalid : OpeningBalanceParseResult
}

/**
 * Parses user input for an opening balance: a non-negative VND amount. Blank, invalid, negative
 * and overflowing input is rejected; nothing is written to the database from here.
 */
object OpeningBalanceInput {
    fun parse(raw: String?): OpeningBalanceParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return OpeningBalanceParseResult.Invalid
        if (trimmed.startsWith("-")) return OpeningBalanceParseResult.Invalid
        val value = Money.parseVnd(trimmed) ?: return OpeningBalanceParseResult.Invalid
        if (value < 0L) return OpeningBalanceParseResult.Invalid
        return OpeningBalanceParseResult.Valid(value)
    }
}
