package vn.sothuchi.domain

sealed interface AmountParseResult {
    data class Valid(val valueVnd: Long) : AmountParseResult
    data object Invalid : AmountParseResult
}

/**
 * Parses a positive VND transaction amount (manual entry/edit). Uses the single [Money] grammar;
 * blank, zero, negative, invalid and overflowing input is rejected.
 */
object AmountInput {
    fun parse(raw: String?): AmountParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return AmountParseResult.Invalid
        if (trimmed.startsWith("-")) return AmountParseResult.Invalid
        val value = Money.parseVnd(trimmed) ?: return AmountParseResult.Invalid
        if (value <= 0L) return AmountParseResult.Invalid
        return AmountParseResult.Valid(value)
    }
}
