package vn.sothuchi.domain

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.parse.NotificationParser
import vn.sothuchi.domain.parse.ParsedTransaction
import vn.sothuchi.domain.parse.ParserRegistry

class NotificationProcessorTest {

    private val processor = NotificationProcessor(ParserRegistry.default())

    private fun vcbContent() = NotificationContent(
        title = "Vietcombank",
        text = "VCB: TK ****0001 ghi no -120.000 VND. So du: 1.000.000 VND",
    )

    private fun bidvContent() = NotificationContent(
        title = "BIDV",
        text = "BIDV: TK ****0002 ghi co +500.000 VND. So du: 2.000.000 VND",
    )

    private fun zaloContent() = NotificationContent(
        title = "ZaloPay",
        text = "Thanh toan thanh cong 100.000đ tai SYNTHETIC SHOP",
    )

    @Test
    fun disallowedPackagesAreDroppedBeforeExtraction() {
        val disallowed = listOf(
            "com.vcb",
            "COM.VCB",
            "com.VCB.app",
            "com.VCB ",
            "com.vnpay.bidv2",
            "com.vnpay.bidv.app",
            "com.zing.zalo",
            "vn.com.vng.zalopay.extra",
            "vn.com.vng.zalopay ",
            "",
            null,
        )
        for (packageName in disallowed) {
            var extractorCalled = false
            val result = processor.process(packageName, "tag:synthetic-1", 1_700_000_000_000L) {
                extractorCalled = true
                vcbContent()
            }
            assertNull("package must be dropped: $packageName", result)
            assertFalse("extractor must not run for: $packageName", extractorCalled)
        }
    }

    @Test
    fun allowedPackagesProduceDraftsWithExpectedFields() {
        val postTime = 1_700_000_000_000L

        val vcbDraft = processor.process("com.VCB", "tag:syn-vcb", postTime) { vcbContent() }
        assertNotNull(vcbDraft)
        assertEquals(TransactionSource.VCB, vcbDraft!!.source)
        assertEquals(120_000L, vcbDraft.amountVnd)
        assertEquals(Direction.OUT, vcbDraft.direction)
        assertEquals(postTime, vcbDraft.occurredAtEpochMs)
        assertEquals(1_000_000L, vcbDraft.balanceVnd)
        assertEquals(DedupeKey.compute("com.VCB", "tag:syn-vcb", postTime), vcbDraft.dedupeKey)

        val bidvDraft = processor.process("com.vnpay.bidv", "tag:syn-bidv", postTime + 1) { bidvContent() }
        assertNotNull(bidvDraft)
        assertEquals(TransactionSource.BIDV, bidvDraft!!.source)
        assertEquals(500_000L, bidvDraft.amountVnd)
        assertEquals(Direction.IN, bidvDraft.direction)
        assertEquals(postTime + 1, bidvDraft.occurredAtEpochMs)
        assertEquals(2_000_000L, bidvDraft.balanceVnd)

        val zaloDraft = processor.process("vn.com.vng.zalopay", "tag:syn-zalo", postTime + 2) { zaloContent() }
        assertNotNull(zaloDraft)
        assertEquals(TransactionSource.ZALOPAY, zaloDraft!!.source)
        assertEquals(100_000L, zaloDraft.amountVnd)
        assertEquals(Direction.OUT, zaloDraft.direction)
        assertEquals(postTime + 2, zaloDraft.occurredAtEpochMs)
        assertNull(zaloDraft.balanceVnd)
    }

    @Test
    fun missingKeyOrPackageIsDropped() {
        assertNull(processor.process("com.VCB", null, 1L) { vcbContent() })
        assertNull(processor.process(null, "tag:syn-1", 1L) { vcbContent() })
    }

    @Test
    fun missingParserDropsNotification() {
        val emptyProcessor = NotificationProcessor(ParserRegistry(emptyList()))
        var extractorCalled = false
        val result = emptyProcessor.process("com.VCB", "tag:syn-1", 1L) {
            extractorCalled = true
            vcbContent()
        }
        assertNull(result)
        assertTrue(extractorCalled)
    }

    @Test
    fun extractionExceptionIsDroppedSilentlyWithoutOutput() {
        val originalOut = System.out
        val originalErr = System.err
        val captured = ByteArrayOutputStream()
        val printStream = PrintStream(captured, true)
        val result: Draft?
        try {
            System.setOut(printStream)
            System.setErr(printStream)
            result = processor.process("com.VCB", "tag:syn-err", 1L) {
                throw IllegalStateException("SYNTHETIC_RAW_SECRET_123")
            }
        } finally {
            System.setOut(originalOut)
            System.setErr(originalErr)
        }
        assertNull(result)
        val output = captured.toString()
        assertEquals("", output)
        assertFalse(output.contains("SYNTHETIC_RAW_SECRET_123"))
    }

    @Test
    fun parserReturningNonPositiveAmountIsDropped() {
        val zeroParser = object : NotificationParser {
            override val source: TransactionSource = TransactionSource.VCB
            override fun parse(content: NotificationContent): ParsedTransaction =
                ParsedTransaction(0L, Direction.IN, null)
        }
        val zeroProcessor = NotificationProcessor(ParserRegistry(listOf(zeroParser)))
        assertNull(zeroProcessor.process("com.VCB", "tag:syn-1", 1L) { vcbContent() })

        val negativeParser = object : NotificationParser {
            override val source: TransactionSource = TransactionSource.VCB
            override fun parse(content: NotificationContent): ParsedTransaction =
                ParsedTransaction(-5L, Direction.OUT, null)
        }
        val negativeProcessor = NotificationProcessor(ParserRegistry(listOf(negativeParser)))
        assertNull(negativeProcessor.process("com.VCB", "tag:syn-1", 1L) { vcbContent() })
    }

    @Test
    fun authContentIsDroppedBeforeParsing() {
        val otpContent = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. OTP123456. So du: 1.000.000 VND",
        )
        assertNull(processor.process("com.VCB", "tag:syn-otp", 1L) { otpContent })
    }

    @Test
    fun verificationCodeWordingIsDroppedBeforeParsing() {
        val mixedNormalized = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. Ma xac minh 123456. So du: 1.000.000 VND",
        )
        assertNull(processor.process("com.VCB", "tag:syn-ma-xac-minh-1", 1L) { mixedNormalized })

        val mixedRaw = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. Mã xác minh 123456. So du: 1.000.000 VND",
        )
        assertNull(processor.process("com.VCB", "tag:syn-ma-xac-minh-2", 2L) { mixedRaw })

        val standalone = NotificationContent(
            title = "Vietcombank",
            text = "Ma xac minh 123456",
        )
        assertNull(processor.process("com.VCB", "tag:syn-ma-xac-minh-3", 3L) { standalone })
    }

    @Test
    fun nonFinancialContentIsDroppedBeforeParsing() {
        val promoContent = NotificationContent(
            title = "Vietcombank",
            text = "VCB: Hoan tien 10% khi thanh toan 100.000 VND",
        )
        assertNull(processor.process("com.VCB", "tag:syn-promo", 1L) { promoContent })

        val unknownContent = NotificationContent(title = "Vietcombank", text = "Xin chao quy khach")
        assertNull(processor.process("com.VCB", "tag:syn-unknown", 1L) { unknownContent })
    }

    @Test
    fun transactionCodeIsNotDroppedAsAuth() {
        val content = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. Ma giao dich 987654. So du: 1.000.000 VND",
        )
        val draft = processor.process("com.VCB", "tag:syn-code", 42L) { content }
        assertNotNull(draft)
        assertEquals(120_000L, draft!!.amountVnd)
        assertEquals(Direction.OUT, draft.direction)
        assertEquals(1_000_000L, draft.balanceVnd)
    }

    @Test
    fun draftToStringDoesNotContainRawNotificationText() {
        val sentinel = "SYNTHETIC_RAW_SENTINEL_999"
        val content = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. Noi dung: $sentinel. So du: 1.000.000 VND",
        )
        val draft = processor.process("com.VCB", "tag:syn-to-string", 42L) { content }
        assertNotNull(draft)
        assertFalse(draft.toString().contains(sentinel))
    }
}
