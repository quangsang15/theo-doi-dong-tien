package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    @Test
    fun parsesDotThousandsSeparator() {
        assertEquals(50_000L, Money.parseVnd("50.000"))
        assertEquals(1_234_567L, Money.parseVnd("1.234.567"))
        assertEquals(1_234_567_890L, Money.parseVnd("1.234.567.890"))
    }

    @Test
    fun parsesCommaThousandsSeparator() {
        assertEquals(50_000L, Money.parseVnd("50,000"))
        assertEquals(1_234_567L, Money.parseVnd("1,234,567"))
        assertEquals(1_234_567_890L, Money.parseVnd("1,234,567,890"))
    }

    @Test
    fun parsesCurrencySuffixes() {
        assertEquals(50_000L, Money.parseVnd("50.000đ"))
        assertEquals(50_000L, Money.parseVnd("50.000 VND"))
        assertEquals(50_000L, Money.parseVnd("50.000₫"))
        assertEquals(50_000L, Money.parseVnd("50.000 đồng"))
        assertEquals(50_000L, Money.parseVnd("50.000 dong"))
        assertEquals(50_000L, Money.parseVnd("50.000vnđ"))
        assertEquals(50_000L, Money.parseVnd("50000"))
    }

    @Test
    fun parsesSignedAmounts() {
        assertEquals(120_000L, Money.parseVnd("+120.000"))
        assertEquals(-120_000L, Money.parseVnd("-120.000"))
        assertEquals(-120_000L, Money.parseVnd("-120.000đ"))
    }

    @Test
    fun parsesLargeBillionsWithinLongRange() {
        assertEquals(12_345_678_900L, Money.parseVnd("12.345.678.900"))
        assertEquals(99_000_000_000L, Money.parseVnd("99,000,000,000 VND"))
        assertEquals(9_223_372_036_854_775_807L, Money.parseVnd("9223372036854775807"))
    }

    @Test
    fun rejectsInvalidOrUnparseableValues() {
        assertNull(Money.parseVnd(""))
        assertNull(Money.parseVnd("   "))
        assertNull(Money.parseVnd("abc"))
        assertNull(Money.parseVnd("12.34"))
        assertNull(Money.parseVnd("1.23"))
        assertNull(Money.parseVnd("50.000 VND extra"))
        assertNull(Money.parseVnd("999999999999999999999999999999"))
    }

    @Test
    fun formatsVndWithVietnameseGrouping() {
        assertEquals("0", Money.formatVnd(0))
        assertEquals("999", Money.formatVnd(999))
        assertEquals("1.000", Money.formatVnd(1_000))
        assertEquals("50.000", Money.formatVnd(50_000))
        assertEquals("1.234.567", Money.formatVnd(1_234_567))
        assertEquals("1.234.567.890", Money.formatVnd(1_234_567_890))
        assertEquals("-50.000", Money.formatVnd(-50_000))
        assertEquals("9.223.372.036.854.775.807", Money.formatVnd(Long.MAX_VALUE))
    }
}
