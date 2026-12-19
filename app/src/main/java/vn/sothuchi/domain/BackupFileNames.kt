package vn.sothuchi.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Timestamp-only default export filename (never contains amounts, names or account data).
 */
object BackupFileNames {
    private val PATTERN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun defaultExportName(epochMs: Long, zoneId: ZoneId): String {
        val stamp = Instant.ofEpochMilli(epochMs).atZone(zoneId).format(PATTERN)
        return "so-thu-chi-backup-$stamp.json"
    }
}
