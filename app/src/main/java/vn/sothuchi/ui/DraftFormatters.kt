package vn.sothuchi.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object DraftFormatters {
    private val DATE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    fun formatOccurredAt(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(DATE_TIME_FORMAT)
}
