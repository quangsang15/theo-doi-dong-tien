package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningBalanceInputTest {

    private fun valid(raw: String?): Long {
        val result = OpeningBalanceInput.parse(raw)
        assertEquals("expected valid but was $result", OpeningBalanceParseResult.Valid::class.java, result::class.java)
        return (result as OpeningBalanceParseResult.Valid).valueVnd
    }

    private fun assertInvalid(raw: String?) {
        assertEquals(OpeningBalanceParseResult.Invalid, OpeningBalanceInput.parse(raw))
    }

    @Test
    fun parsesPlainDigits() {
        assertEquals(1_000_000L, valid("1000000"))
        assertEquals(0L, valid("0"))
    }

    @Test
    fun parsesDotAndCommaGrouping() {
        assertEquals(1_234_567L, valid("1.234.567"))
        assertEquals(1_234_567L, valid("1,234,567"))
    }

    @Test
    fun parsesOptionalCurrencySuffix() {
        assertEquals(50_000L, valid("50.000đ"))
        assertEquals(50_000L, valid("50.000 VND"))
    }

    @Test
    fun trimsWhitespace() {
        assertEquals(75_000L, valid("  75.000  "))
    }

    @Test
    fun rejectsBlankAndNull() {
        assertInvalid(null)
        assertInvalid("")
        assertInvalid("   ")
    }

    @Test
    fun rejectsNonNumeric() {
        assertInvalid("abc")
        assertInvalid("12.34")
        assertInvalid("50.000 VND extra")
    }

    @Test
    fun rejectsNegativeAndNegativeZero() {
        assertInvalid("-1")
        assertInvalid("-50.000")
        assertInvalid("-0")
    }

    @Test
    fun rejectsOverflow() {
        assertInvalid("999999999999999999999999999999")
    }

    @Test
    fun zeroIsAccepted() {
        assertEquals(0L, valid("0"))
    }
}
