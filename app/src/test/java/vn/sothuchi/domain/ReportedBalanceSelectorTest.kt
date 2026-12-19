package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportedBalanceSelectorTest {

    private fun draft(
        id: Long,
        occurredAtEpochMs: Long,
        balanceVnd: Long?,
        source: TransactionSource = TransactionSource.VCB,
        status: DraftStatus = DraftStatus.DRAFT,
    ) = DraftRecord(
        id = id,
        source = source,
        amountVnd = 10_000L,
        direction = Direction.OUT,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = "syn-$id",
        note = null,
        status = status,
    )

    @Test
    fun returnsNullWhenNoDrafts() {
        assertNull(ReportedBalanceSelector.latestFor(emptyList(), TransactionSource.VCB))
    }

    @Test
    fun returnsNullWhenAllBalancesAreNull() {
        val drafts = listOf(draft(1, 1_000L, null), draft(2, 2_000L, null))
        assertNull(ReportedBalanceSelector.latestFor(drafts, TransactionSource.VCB))
    }

    @Test
    fun selectsLatestByTimeAmongNonNullBalances() {
        val drafts = listOf(
            draft(1, 1_000L, 100_000L),
            draft(2, 3_000L, 300_000L),
            draft(3, 2_000L, 200_000L),
        )
        val result = ReportedBalanceSelector.latestFor(drafts, TransactionSource.VCB)
        assertEquals(ReportedBalance(300_000L, 3_000L), result)
    }

    @Test
    fun ignoresNullBalancesEvenWhenNewer() {
        val drafts = listOf(
            draft(1, 1_000L, 100_000L),
            draft(2, 5_000L, null),
        )
        val result = ReportedBalanceSelector.latestFor(drafts, TransactionSource.VCB)
        assertEquals(ReportedBalance(100_000L, 1_000L), result)
    }

    @Test
    fun breaksTimeTieByLargestId() {
        val drafts = listOf(
            draft(5, 2_000L, 500_000L),
            draft(9, 2_000L, 900_000L),
            draft(7, 2_000L, 700_000L),
        )
        val result = ReportedBalanceSelector.latestFor(drafts, TransactionSource.VCB)
        assertEquals(ReportedBalance(900_000L, 2_000L), result)
    }

    @Test
    fun considersAllDraftStatuses() {
        val drafts = listOf(
            draft(1, 1_000L, 111_000L, status = DraftStatus.DRAFT),
            draft(2, 2_000L, 222_000L, status = DraftStatus.CONFIRMED),
            draft(3, 3_000L, 333_000L, status = DraftStatus.SKIPPED),
        )
        val result = ReportedBalanceSelector.latestFor(drafts, TransactionSource.VCB)
        assertEquals(ReportedBalance(333_000L, 3_000L), result)
    }

    @Test
    fun filtersBySource() {
        val drafts = listOf(
            draft(1, 1_000L, 100_000L, source = TransactionSource.BIDV),
            draft(2, 2_000L, 200_000L, source = TransactionSource.VCB),
        )
        assertEquals(
            ReportedBalance(100_000L, 1_000L),
            ReportedBalanceSelector.latestFor(drafts, TransactionSource.BIDV),
        )
        assertNull(ReportedBalanceSelector.latestFor(drafts, TransactionSource.ZALOPAY))
    }
}
