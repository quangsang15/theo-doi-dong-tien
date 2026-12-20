package vn.sothuchi.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.TransactionSource

class SourceBrandColorsTest {

    private fun channel(argb: Int, shift: Int): Double = ((argb shr shift) and 0xFF) / 255.0

    private fun linear(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)

    private fun luminance(argb: Int): Double {
        val r = linear(channel(argb, 16))
        val g = linear(channel(argb, 8))
        val b = linear(channel(argb, 0))
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(first: Int, second: Int): Double {
        val a = luminance(first)
        val b = luminance(second)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun brandColorsAreExactArgbValues() {
        assertEquals(0xFF006B3F.toInt(), SourceBrandColors.backgroundArgb(TransactionSource.VCB))
        assertEquals(0xFF005BAA.toInt(), SourceBrandColors.backgroundArgb(TransactionSource.BIDV))
        assertEquals(0xFF007A8A.toInt(), SourceBrandColors.backgroundArgb(TransactionSource.ZALOPAY))
        assertEquals(0xFFFFFFFF.toInt(), SourceBrandColors.textArgb())
    }

    @Test
    fun whiteTextMeetsWcagAaContrastOnEveryBrandColor() {
        TransactionSource.entries.forEach { source ->
            val ratio = contrast(SourceBrandColors.backgroundArgb(source), SourceBrandColors.textArgb())
            assertTrue("$source contrast=$ratio", ratio >= 4.5)
        }
    }
}
