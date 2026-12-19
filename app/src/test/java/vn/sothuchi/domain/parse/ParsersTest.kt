package vn.sothuchi.domain.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.NotificationContent

class ParsersTest {

    private val vcb = VcbParser()
    private val bidv = BidvParser()
    private val zaloPay = ZaloPayParser()

    private fun content(text: String, title: String? = "Synthetic Bank") =
        NotificationContent(title = title, text = text)

    // --- VCB ---

    @Test
    fun vcbInWithBalanceIgnoresBalanceFluctuationPhrase() {
        val parsed = vcb.parse(
            content(
                text = "VCB Digibank: TK ****0001 bien dong so du: +50.000 VND. " +
                    "So du: 1.250.000 VND. Noi dung: SYNTHETIC TEST",
            ),
        )
        assertEquals(ParsedTransaction(50_000L, Direction.IN, 1_250_000L), parsed)
    }

    @Test
    fun vcbOutWithBalance() {
        val parsed = vcb.parse(
            content(
                text = "VCB: TK ****0001 PS: -120.000 VND luc 10:30 18/12/2026. " +
                    "So du moi: 880.000 VND. Noi dung: SYNTHETIC SHOP",
            ),
        )
        assertEquals(ParsedTransaction(120_000L, Direction.OUT, 880_000L), parsed)
    }

    @Test
    fun vcbLargeBillions() {
        val parsed = vcb.parse(
            content(text = "VCB: TK ****0001 +12.345.678.900 VND. So du: 99.000.000.000 VND"),
        )
        assertEquals(ParsedTransaction(12_345_678_900L, Direction.IN, 99_000_000_000L), parsed)
    }

    @Test
    fun vcbTangKeywordMeansIn() {
        val parsed = vcb.parse(
            content(text = "VCB: TK ****0001 tang 2.000.000 VND. So du: 5.000.000 VND"),
        )
        assertEquals(ParsedTransaction(2_000_000L, Direction.IN, 5_000_000L), parsed)
    }

    @Test
    fun vcbGiamKeywordMeansOut() {
        val parsed = vcb.parse(
            content(text = "VCB: TK ****0001 giam 500.000 VND. So du: 5.000.000 VND"),
        )
        assertEquals(ParsedTransaction(500_000L, Direction.OUT, 5_000_000L), parsed)
    }

    @Test
    fun tangGiftWithDiacriticsIsNotDirection() {
        assertNull(vcb.parse(content(text = "Tặng quà 50.000 VND")))
    }

    @Test
    fun giamInDifferentWordWithDiacriticsIsNotDirection() {
        assertNull(vcb.parse(content(text = "Giám đốc 50.000 VND")))
    }

    @Test
    fun vcbBalanceFirstThenAmount() {
        val parsed = vcb.parse(
            content(text = "So du: 5.000.000 VND. Ban da thanh toan 50.000đ"),
        )
        assertEquals(ParsedTransaction(50_000L, Direction.OUT, 5_000_000L), parsed)
    }

    @Test
    fun vcbFollowingDirectionKeyword() {
        val parsed = vcb.parse(content(text = "VCB: So tien 60.000đ duoc ghi co"))
        assertEquals(ParsedTransaction(60_000L, Direction.IN, null), parsed)
    }

    @Test
    fun vcbBalanceFluctuationOnlyHasNoBalance() {
        val parsed = vcb.parse(content(text = "VCB: TK ****0001 bien dong so du: -30.000 VND"))
        assertEquals(ParsedTransaction(30_000L, Direction.OUT, null), parsed)
    }

    @Test
    fun vcbNegativeBalanceIsKept() {
        val parsed = vcb.parse(
            content(text = "VCB: TK ****0001 ghi no 100.000 VND. So du: -50.000 VND"),
        )
        assertEquals(ParsedTransaction(100_000L, Direction.OUT, -50_000L), parsed)
    }

    @Test
    fun vcbCommaSeparators() {
        val parsed = vcb.parse(
            content(text = "VCB: TK ****0001 -75,500 VND. So du: 1,000,000 VND"),
        )
        assertEquals(ParsedTransaction(75_500L, Direction.OUT, 1_000_000L), parsed)
    }

    @Test
    fun vcbAmountAndBalanceAcrossSlots() {
        val parsed = vcb.parse(
            NotificationContent(
                title = "VCB: -120.000 VND",
                text = "So du: 1.000.000 VND",
            ),
        )
        assertEquals(ParsedTransaction(120_000L, Direction.OUT, 1_000_000L), parsed)
    }

    // --- BIDV ---

    @Test
    fun bidvOutWithCurrentBalance() {
        val parsed = bidv.parse(
            content(
                text = "BIDV SmartBanking: TK ****0002 ghi no 250.000 VND. " +
                    "So du hien tai: 3.000.000 VND. Noi dung: SYNTHETIC BILL",
            ),
        )
        assertEquals(ParsedTransaction(250_000L, Direction.OUT, 3_000_000L), parsed)
    }

    @Test
    fun bidvInWithBalanceAfterTransaction() {
        val parsed = bidv.parse(
            content(
                text = "BIDV: TK ****0002 ghi co 1.500.000 VND. So du sau giao dich: 4.500.000 VND",
            ),
        )
        assertEquals(ParsedTransaction(1_500_000L, Direction.IN, 4_500_000L), parsed)
    }

    @Test
    fun bidvSignedPsAmount() {
        val parsed = bidv.parse(
            content(text = "BIDV: TK ****0002 PS -1.000.000 VND. So du: 2.000.000 VND"),
        )
        assertEquals(ParsedTransaction(1_000_000L, Direction.OUT, 2_000_000L), parsed)
    }

    @Test
    fun bidvSdBalanceAbbreviation() {
        val parsed = bidv.parse(
            content(text = "BIDV: TK ****0002 +200.000 VND. SD: 800.000 VND"),
        )
        assertEquals(ParsedTransaction(200_000L, Direction.IN, 800_000L), parsed)
    }

    // --- ZaloPay ---

    @Test
    fun zaloPayPaymentIsOutWithoutBalance() {
        val parsed = zaloPay.parse(
            content(text = "Thanh toan thanh cong 100.000đ tai SYNTHETIC SHOP", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(100_000L, Direction.OUT, null), parsed)
    }

    @Test
    fun zaloPayReceivedMoneyIsIn() {
        val parsed = zaloPay.parse(
            content(text = "Ban da nhan duoc 50.000đ tu SYNTHETIC FRIEND", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(50_000L, Direction.IN, null), parsed)
    }

    @Test
    fun zaloPayTransferIsOut() {
        val parsed = zaloPay.parse(
            content(text = "Chuyen tien thanh cong 200.000đ", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(200_000L, Direction.OUT, null), parsed)
    }

    @Test
    fun zaloPayDongSymbol() {
        val parsed = zaloPay.parse(content(text = "Nhan tien 75.000₫", title = "ZaloPay"))
        assertEquals(ParsedTransaction(75_000L, Direction.IN, null), parsed)
    }

    @Test
    fun zaloPayReceivedTransferIsIn() {
        val parsed = zaloPay.parse(
            content(text = "Ban nhan duoc chuyen tien 50.000đ", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(50_000L, Direction.IN, null), parsed)
    }

    @Test
    fun zaloPayReceivedTransferKhoanIsIn() {
        val parsed = zaloPay.parse(
            content(text = "Nhan tien chuyen khoan 80.000đ", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(80_000L, Direction.IN, null), parsed)
    }

    @Test
    fun zaloPayCommaAndVndSuffix() {
        val parsed = zaloPay.parse(
            content(text = "ZaloPay: Ban da thanh toan 1,250,000 VND", title = "ZaloPay"),
        )
        assertEquals(ParsedTransaction(1_250_000L, Direction.OUT, null), parsed)
    }

    // --- Fail-closed edge cases ---

    @Test
    fun zeroAmountsAreDropped() {
        assertNull(vcb.parse(content(text = "VCB: +0 VND")))
        assertNull(vcb.parse(content(text = "VCB: -0đ")))
        assertNull(vcb.parse(content(text = "VCB: 0 VND")))
    }

    @Test
    fun notificationWithoutAmountIsDropped() {
        assertNull(vcb.parse(content(text = "VCB: Thong bao moi")))
    }

    @Test
    fun ambiguousSignedAmountsAreDropped() {
        assertNull(vcb.parse(content(text = "VCB: +50.000 VND -20.000 VND")))
    }

    @Test
    fun ambiguousUnsignedAmountsAreDropped() {
        assertNull(vcb.parse(content(text = "VCB: nhan 50.000đ va thanh toan 20.000đ")))
    }

    @Test
    fun unparseableAmountIsDropped() {
        assertNull(vcb.parse(content(text = "VCB: +12.34 VND")))
    }

    @Test
    fun transactionCodeIsNotParsedAsAmount() {
        val parsed = vcb.parse(
            content(
                text = "VCB: TK ****0001 ghi no -120.000 VND. Ma giao dich 987654. " +
                    "So du: 1.000.000 VND",
            ),
        )
        assertEquals(ParsedTransaction(120_000L, Direction.OUT, 1_000_000L), parsed)
    }

    @Test
    fun balanceOnlyNotificationIsDropped() {
        assertNull(vcb.parse(content(text = "VCB: So du: 1.000.000 VND")))
    }

    @Test
    fun blankContentIsDropped() {
        assertNull(vcb.parse(NotificationContent()))
        assertNull(bidv.parse(NotificationContent(title = " ", text = "")))
        assertNull(zaloPay.parse(NotificationContent()))
    }
}
