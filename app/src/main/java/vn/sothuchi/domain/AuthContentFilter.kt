package vn.sothuchi.domain

/**
 * OTP/auth-first fail-closed filter. Scans every text slot (title, text, bigText, textLines,
 * subText, summaryText, infoText, ticker, text-like extras) and drops anything that looks like
 * an authentication code or security message, before any financial parsing happens.
 */
object AuthContentFilter {
    private val NORMALIZED_PATTERNS: List<Regex> = listOf(
        Regex("otp"),
        Regex("2fa"),
        Regex("mfa"),
        Regex("passcode"),
        Regex("password"),
        Regex("mat\\s*khau"),
        Regex("token"),
        Regex("oauth"),
        Regex("xac\\s*thuc"),
        Regex("ma\\s*khoa"),
        Regex("ma\\s*xac\\s*nhan"),
        Regex("ma\\s*xac\\s*minh"),
        Regex("ma\\s*bao\\s*mat"),
        Regex("(?<![a-z])pin(?![a-z])"),
    )

    private val RAW_PATTERNS: List<Regex> = listOf(
        Regex("otp"),
        Regex("2fa"),
        Regex("mfa"),
        Regex("passcode"),
        Regex("password"),
        Regex("mật\\s*khẩu"),
        Regex("token"),
        Regex("oauth"),
        Regex("xác\\s*thực"),
        Regex("mã\\s*khóa"),
        Regex("mã\\s*xác\\s*nhận"),
        Regex("mã\\s*xác\\s*minh"),
        Regex("mã\\s*bảo\\s*mật"),
        Regex("(?<![a-z])pin(?![a-z])"),
    )

    fun containsAuthContent(content: NotificationContent): Boolean {
        for (text in content.allTexts()) {
            val rawLower = text.lowercase()
            if (RAW_PATTERNS.any { it.containsMatchIn(rawLower) }) return true
            val normalized = TextNormalizer.normalize(text)
            if (NORMALIZED_PATTERNS.any { it.containsMatchIn(normalized) }) return true
        }
        return false
    }
}
