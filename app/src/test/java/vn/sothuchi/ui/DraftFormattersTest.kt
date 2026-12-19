package vn.sothuchi.ui

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DraftFormattersTest {

    @Test
    fun formatsEpochInHoChiMinhTime() {
        val epochMs = Instant.parse("2026-12-18T03:30:00Z").toEpochMilli()
        assertEquals(
            "18/12/2026 10:30",
            DraftFormatters.formatOccurredAt(epochMs, ZoneId.of("Asia/Ho_Chi_Minh")),
        )
    }

    @Test
    fun formatsEpochZeroInUtc() {
        assertEquals("01/01/1970 00:00", DraftFormatters.formatOccurredAt(0L, ZoneId.of("UTC")))
    }
}
