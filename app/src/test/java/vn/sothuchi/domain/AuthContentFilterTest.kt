package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthContentFilterTest {

    private val safeFinancialText = "VCB: TK ****0001 ghi no -120.000 VND. So du: 1.000.000 VND"

    private fun content(
        title: String? = "Vietcombank",
        text: String? = safeFinancialText,
        bigText: String? = null,
        textLines: List<String> = emptyList(),
        subText: String? = null,
        summaryText: String? = null,
        infoText: String? = null,
        tickerText: String? = null,
        extraTexts: List<String> = emptyList(),
    ) = NotificationContent(
        title = title,
        text = text,
        bigText = bigText,
        textLines = textLines,
        subText = subText,
        summaryText = summaryText,
        infoText = infoText,
        tickerText = tickerText,
        extraTexts = extraTexts,
    )

    @Test
    fun detectsAuthTextInEveryTextSlot() {
        val slotContents = listOf(
            "title" to content(title = "OTP123456"),
            "text" to content(text = "OTP123456"),
            "bigText" to content(bigText = "OTP123456"),
            "textLines" to content(textLines = listOf("line 1", "OTP123456")),
            "subText" to content(subText = "OTP123456"),
            "summaryText" to content(summaryText = "OTP123456"),
            "infoText" to content(infoText = "OTP123456"),
            "tickerText" to content(tickerText = "OTP123456"),
            "extraTexts" to content(extraTexts = listOf("SYNTHETIC", "OTP123456")),
        )
        for ((slot, content) in slotContents) {
            assertTrue("auth text in $slot must be detected", AuthContentFilter.containsAuthContent(content))
        }
    }

    @Test
    fun detectsAllAuthVariants() {
        val variants = listOf(
            "OTP123456",
            "OTP 123456",
            "OTP: 123456",
            "otp123456",
            "2FA code 123456",
            "2fa",
            "MFA 123456",
            "mfa required",
            "Smart OTP 123456",
            "Soft OTP 123456",
            "Mã khóa thẻ 123456",
            "Ma khoa the 123456",
            "MÃ KHÓA THẺ 123456",
            "Mã xác thực 123456",
            "Ma xac thuc 123456",
            "Mã xác nhận 123456",
            "Mã xác minh 123456",
            "Ma xac minh 123456",
            "MÃ XÁC MINH 123456",
            "Mã bảo mật 123456",
            "PIN 123456",
            "Ma PIN 123456",
            "pin123456",
            "passcode 1234",
            "password synthetic",
            "mật khẩu synthetic",
            "mat khau synthetic",
            "token synthetic",
            "oauth consent",
            "xác thực giao dịch",
            "XAC THUC GIAO DICH",
        )
        for (variant in variants) {
            assertTrue(
                "variant must be dropped: $variant",
                AuthContentFilter.containsAuthContent(content(text = variant)),
            )
        }
    }

    @Test
    fun transactionCodeIsNotTreatedAsAuth() {
        val transactionWithCode = content(
            text = "VCB: TK ****0001 ghi no -120.000 VND. Ma giao dich 987654. So du: 1.000.000 VND",
        )
        assertFalse(AuthContentFilter.containsAuthContent(transactionWithCode))
    }

    @Test
    fun ordinaryFinancialContentPassesAuthFilter() {
        assertFalse(AuthContentFilter.containsAuthContent(content()))
        assertFalse(
            AuthContentFilter.containsAuthContent(
                content(title = "BIDV", text = "BIDV: TK ****0002 ghi co +500.000 VND. So du: 2.000.000 VND"),
            ),
        )
        assertFalse(
            AuthContentFilter.containsAuthContent(
                content(title = "ZaloPay", text = "Thanh toan thanh cong 100.000đ"),
            ),
        )
    }

    @Test
    fun notificationContentToStringDoesNotExposeText() {
        val sentinel = "SYNTHETIC_SENSITIVE_SENTINEL_42"
        val content = content(title = sentinel, text = sentinel, extraTexts = listOf(sentinel))
        assertFalse(content.toString().contains(sentinel))
        assertEquals(sentinel, content.title)
    }
}
