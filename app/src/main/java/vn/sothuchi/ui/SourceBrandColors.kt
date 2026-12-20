package vn.sothuchi.ui

import vn.sothuchi.domain.TransactionSource

/**
 * Pure-Kotlin ARGB brand background colors for the inbox balance card. Every background keeps a
 * WCAG 2.1 contrast ratio >= 4.5:1 against white card text (verified by JVM test).
 */
object SourceBrandColors {
    const val VCB_ARGB: Int = 0xFF006B3F.toInt()
    const val BIDV_ARGB: Int = 0xFF005BAA.toInt()
    const val ZALOPAY_ARGB: Int = 0xFF007A8A.toInt()
    const val TEXT_WHITE_ARGB: Int = 0xFFFFFFFF.toInt()

    fun backgroundArgb(source: TransactionSource): Int = when (source) {
        TransactionSource.VCB -> VCB_ARGB
        TransactionSource.BIDV -> BIDV_ARGB
        TransactionSource.ZALOPAY -> ZALOPAY_ARGB
    }

    fun textArgb(): Int = TEXT_WHITE_ARGB
}
