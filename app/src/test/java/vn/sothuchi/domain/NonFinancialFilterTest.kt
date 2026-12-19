package vn.sothuchi.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NonFinancialFilterTest {

    @Test
    fun dropsPercentagePromotions() {
        val content = NotificationContent(
            title = "Vietcombank",
            text = "VCB: Hoan tien 10% khi thanh toan 100.000 VND",
        )
        assertTrue(NonFinancialFilter.isNonFinancial(content))
    }

    @Test
    fun dropsPromotionalAndServiceKeywords() {
        val texts = listOf(
            "Khuyen mai danh cho khach hang than thiet",
            "Ưu đãi đặc biệt hôm nay",
            "Giảm giá 50.000đ cho đơn hàng",
            "Nhắc nợ khoản vay đến hạn",
            "Thông báo dịch vụ mới",
            "Sự kiện triển khai chương trình",
            "Voucher 100.000đ",
            "Quà tặng hấp dẫn",
            "Chúc mừng sinh nhật quý khách",
            "Đăng nhập thành công trên thiết bị mới",
        )
        for (text in texts) {
            assertTrue(
                "must be non-financial: $text",
                NonFinancialFilter.isNonFinancial(NotificationContent(title = "Synthetic", text = text)),
            )
        }
    }

    @Test
    fun dropsEmptyOrBlankContent() {
        assertTrue(NonFinancialFilter.isNonFinancial(NotificationContent()))
        assertTrue(NonFinancialFilter.isNonFinancial(NotificationContent(title = " ", text = "")))
        assertTrue(NonFinancialFilter.isNonFinancial(NotificationContent(textLines = listOf("", "  "))))
    }

    @Test
    fun allowsOrdinaryFinancialContent() {
        assertFalse(
            NonFinancialFilter.isNonFinancial(
                NotificationContent(
                    title = "Vietcombank",
                    text = "VCB: TK ****0001 ghi no -120.000 VND. So du: 1.000.000 VND",
                ),
            ),
        )
        assertFalse(
            NonFinancialFilter.isNonFinancial(
                NotificationContent(title = "ZaloPay", text = "Thanh toan thanh cong 100.000đ"),
            ),
        )
    }
}
