package vn.sothuchi.domain

/**
 * Fail-closed filter for promotional, service and other non-financial notifications.
 * Percentage signs are dropped as well (marketing precedence, same as the earlier probe).
 */
object NonFinancialFilter {
    private val KEYWORDS: List<String> = listOf(
        "khuyen mai",
        "uu dai",
        "giam gia",
        "voucher",
        "coupon",
        "ma giam",
        "qua tang",
        "minigame",
        "trung thuong",
        "su kien",
        "trien khai",
        "dich vu",
        "nhac no",
        "nhac thanh toan",
        "sap den han",
        "den han",
        "qua han",
        "lai suat",
        "vay von",
        "mo the",
        "nang cap",
        "phien ban moi",
        "cap nhat ung dung",
        "chuc mung",
        "sinh nhat",
        "dang nhap",
        "bao tri",
        "tam ngung",
        "quang cao",
        "thong bao he thong",
    )

    fun isNonFinancial(content: NotificationContent): Boolean {
        val combined = content.combinedText()
        if (combined.isBlank()) return true
        if (combined.contains('%')) return true
        val normalized = TextNormalizer.normalize(combined)
        return KEYWORDS.any { normalized.contains(it) }
    }
}
