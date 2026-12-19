package vn.sothuchi.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

sealed interface DateTimeParseResult {
    data class Valid(val epochMs: Long) : DateTimeParseResult
    data object Invalid : DateTimeParseResult
}

/**
 * Strict `dd/MM/yyyy HH:mm` local date-time parsing/formatting using `java.time`. No timezone
 * metadata is stored: only the resulting epoch milliseconds (must be >= 0).
 */
object DateTimeInput {
    private val FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm").withResolverStyle(ResolverStyle.STRICT)

    fun parse(raw: String?, zoneId: ZoneId): DateTimeParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return DateTimeParseResult.Invalid
        return try {
            val local = LocalDateTime.parse(trimmed, FORMATTER)
            val epochMs = local.atZone(zoneId).toInstant().toEpochMilli()
            if (epochMs < 0L) DateTimeParseResult.Invalid else DateTimeParseResult.Valid(epochMs)
        } catch (_: Exception) {
            DateTimeParseResult.Invalid
        }
    }

    fun format(epochMs: Long, zoneId: ZoneId): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(FORMATTER)
}
