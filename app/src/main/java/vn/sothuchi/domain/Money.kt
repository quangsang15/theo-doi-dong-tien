package vn.sothuchi.domain

/**
 * VND money helpers. Amounts are always integer [Long] dong.
 */
object Money {
    private val VND_PATTERN = Regex(
        """^([+-])?\s*(\d{1,3}(?:[.,]\d{3})+|\d+)\s*(?:đồng|dong|đ|₫|vnd|vnđ|d)?$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Parses a VND amount token into [Long] dong. Accepts optional sign, `.`/`,` thousands
     * separators and an optional `đ`/`₫`/`VND`/`VNĐ`/`đồng` suffix. Returns null when invalid.
     */
    fun parseVnd(raw: String): Long? {
        val match = VND_PATTERN.matchEntire(raw.trim()) ?: return null
        val sign = if (match.groupValues[1] == "-") -1L else 1L
        val digits = match.groupValues[2].replace(".", "").replace(",", "")
        val value = digits.toLongOrNull() ?: return null
        return sign * value
    }

    /**
     * Formats dong with Vietnamese grouping (`.` every three digits), without currency unit.
     */
    fun formatVnd(amount: Long): String {
        val text = amount.toString()
        val negative = text.startsWith("-")
        val digits = if (negative) text.substring(1) else text
        val grouped = buildString {
            for ((index, char) in digits.withIndex()) {
                if (index > 0 && (digits.length - index) % 3 == 0) append('.')
                append(char)
            }
        }
        return if (negative) "-$grouped" else grouped
    }
}
