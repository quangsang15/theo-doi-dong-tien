package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceCalculatorTest {

    private fun entry(
        id: Long = 1L,
        source: TransactionSource = TransactionSource.VCB,
        amountVnd: Long = 100_000L,
        direction: Direction = Direction.OUT,
        occurredAtEpochMs: Long = 1_000L,
        note: String? = null,
    ) = LedgerEntry(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
    )

    private fun draft(
        id: Long,
        source: TransactionSource = TransactionSource.VCB,
        balanceVnd: Long? = 500_000L,
        status: DraftStatus = DraftStatus.DRAFT,
        occurredAtEpochMs: Long = 2_000L,
    ) = DraftRecord(
        id = id,
        source = source,
        amountVnd = 120_000L,
        direction = Direction.OUT,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = "syn-$id",
        note = null,
        status = status,
    )

    @Test
    fun openingOnlyWithoutEntries() {
        assertEquals(0L, BalanceCalculator.deriveBalance(0L, emptyList()))
        assertEquals(250_000L, BalanceCalculator.deriveBalance(250_000L, emptyList()))
    }

    @Test
    fun openingPlusIncoming() {
        val entries = listOf(entry(amountVnd = 500_000L, direction = Direction.IN))
        assertEquals(1_500_000L, BalanceCalculator.deriveBalance(1_000_000L, entries))
    }

    @Test
    fun openingMinusOutgoing() {
        val entries = listOf(entry(amountVnd = 120_000L, direction = Direction.OUT))
        assertEquals(880_000L, BalanceCalculator.deriveBalance(1_000_000L, entries))
    }

    @Test
    fun mixedInAndOutEntries() {
        val entries = listOf(
            entry(id = 1, amountVnd = 500_000L, direction = Direction.IN),
            entry(id = 2, amountVnd = 120_000L, direction = Direction.OUT),
            entry(id = 3, amountVnd = 30_000L, direction = Direction.OUT),
        )
        assertEquals(1_350_000L, BalanceCalculator.deriveBalance(1_000_000L, entries))
    }

    @Test
    fun negativeDerivedBalanceIsValid() {
        val entries = listOf(entry(amountVnd = 700_000L, direction = Direction.OUT))
        val derived = BalanceCalculator.deriveBalance(500_000L, entries)
        assertEquals(-200_000L, derived)
        assertEquals("-200.000", Money.formatVnd(derived))
    }

    @Test
    fun largeBillionsAreExact() {
        val entries = listOf(
            entry(id = 1, amountVnd = 12_345_678_900L, direction = Direction.IN),
            entry(id = 2, amountVnd = 1_000_000_000L, direction = Direction.OUT),
        )
        assertEquals(
            12_345_678_900L,
            BalanceCalculator.deriveBalance(1_000_000_000L, entries),
        )
        assertEquals("12.345.678.900", Money.formatVnd(12_345_678_900L))
    }

    @Test
    fun confirmedDuplicateCallDoesNotDoubleCountWhenOnlyOneEntryExists() {
        val entries = listOf(entry(amountVnd = 120_000L, direction = Direction.OUT))
        val first = BalanceCalculator.deriveBalance(1_000_000L, entries)
        val second = BalanceCalculator.deriveBalance(1_000_000L, entries)
        assertEquals(first, second)
        assertEquals(880_000L, first)
    }

    @Test
    fun summarizeUsesOnlyOwnConfirmedEntriesAndKeepsReportedSeparate() {
        val accounts = listOf(
            Account(TransactionSource.VCB, 1_000_000L),
            Account(TransactionSource.BIDV, 0L),
            Account(TransactionSource.ZALOPAY, 0L),
        )
        val entries = listOf(
            entry(id = 1, source = TransactionSource.VCB, amountVnd = 120_000L, direction = Direction.OUT),
            entry(id = 2, source = TransactionSource.BIDV, amountVnd = 500_000L, direction = Direction.IN),
        )
        val drafts = listOf(
            draft(id = 10, source = TransactionSource.VCB, balanceVnd = 777_000L, status = DraftStatus.SKIPPED, occurredAtEpochMs = 5_000L),
            draft(id = 11, source = TransactionSource.VCB, balanceVnd = 111_000L, status = DraftStatus.CONFIRMED, occurredAtEpochMs = 4_000L),
            draft(id = 12, source = TransactionSource.BIDV, balanceVnd = null, status = DraftStatus.DRAFT, occurredAtEpochMs = 6_000L),
        )

        val result = BalanceCalculator.summarize(accounts, entries, drafts).associateBy { it.account.source }

        val vcb = result.getValue(TransactionSource.VCB)
        assertEquals(880_000L, vcb.derivedVnd)
        assertEquals(777_000L, vcb.reportedVnd)
        assertEquals(5_000L, vcb.reportedAtEpochMs)

        val bidv = result.getValue(TransactionSource.BIDV)
        assertEquals(500_000L, bidv.derivedVnd)
        assertNull(bidv.reportedVnd)
        assertNull(bidv.reportedAtEpochMs)

        val zalo = result.getValue(TransactionSource.ZALOPAY)
        assertEquals(0L, zalo.derivedVnd)
        assertNull(zalo.reportedVnd)
    }

    @Test
    fun reportedValueNeverChangesDerivedBalance() {
        val accounts = listOf(Account(TransactionSource.VCB, 1_000_000L))
        val entries = listOf(entry(amountVnd = 120_000L, direction = Direction.OUT))
        val equalReported = BalanceCalculator.summarize(
            accounts,
            entries,
            listOf(draft(id = 1, balanceVnd = 880_000L)),
        ).single()
        val mismatchedReported = BalanceCalculator.summarize(
            accounts,
            entries,
            listOf(draft(id = 1, balanceVnd = 123_456_789L)),
        ).single()
        val negativeReported = BalanceCalculator.summarize(
            accounts,
            entries,
            listOf(draft(id = 1, balanceVnd = -999L)),
        ).single()
        assertEquals(880_000L, equalReported.derivedVnd)
        assertEquals(880_000L, mismatchedReported.derivedVnd)
        assertEquals(880_000L, negativeReported.derivedVnd)
        assertEquals(123_456_789L, mismatchedReported.reportedVnd)
        assertEquals(-999L, negativeReported.reportedVnd)
    }
}
