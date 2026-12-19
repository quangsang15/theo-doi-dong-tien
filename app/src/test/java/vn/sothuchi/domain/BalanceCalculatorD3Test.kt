package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceCalculatorD3Test {

    private fun entry(
        id: Long,
        source: TransactionSource,
        amount: Long,
        direction: Direction,
        kind: LedgerKind,
        personId: Long? = null,
        transferId: Long? = null,
    ) = LedgerEntry(
        id = id,
        source = source,
        amountVnd = amount,
        direction = direction,
        occurredAtEpochMs = 1_000L + id,
        note = null,
        category = null,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    @Test
    fun transferLegsFeeAndDebtCashLegsAffectDerivedBalancesButRemainingDoesNot() {
        val accounts = listOf(
            Account(TransactionSource.VCB, 1_000_000L),
            Account(TransactionSource.BIDV, 0L),
            Account(TransactionSource.ZALOPAY, 0L),
        )
        val entries = listOf(
            // transfer VCB -> BIDV 200,000 fee 5,000
            entry(1, TransactionSource.VCB, 200_000L, Direction.OUT, LedgerKind.TRANSFER, transferId = 1),
            entry(2, TransactionSource.BIDV, 200_000L, Direction.IN, LedgerKind.TRANSFER, transferId = 1),
            entry(3, TransactionSource.VCB, 5_000L, Direction.OUT, LedgerKind.EXPENSE, transferId = 1),
            // lending 300,000 from VCB; collect 100,000 into VCB
            entry(4, TransactionSource.VCB, 300_000L, Direction.OUT, LedgerKind.DEBT_LENDING, personId = 1),
            entry(5, TransactionSource.VCB, 100_000L, Direction.IN, LedgerKind.DEBT_COLLECT, personId = 1),
            // borrowing 50,000 into BIDV; repay 20,000 from BIDV
            entry(6, TransactionSource.BIDV, 50_000L, Direction.IN, LedgerKind.DEBT_BORROWING, personId = 2),
            entry(7, TransactionSource.BIDV, 20_000L, Direction.OUT, LedgerKind.DEBT_REPAY, personId = 2),
        )
        val drafts = listOf(
            DraftRecord(
                1L, TransactionSource.VCB, 10_000L, Direction.OUT, 9_000L, 999_999L, "syn", null, DraftStatus.DRAFT,
            ),
        )
        val summaries = BalanceCalculator.summarize(accounts, entries, drafts).associateBy { it.account.source }
        val vcb = summaries.getValue(TransactionSource.VCB)
        val bidv = summaries.getValue(TransactionSource.BIDV)
        val zalopay = summaries.getValue(TransactionSource.ZALOPAY)
        assertEquals(1_000_000L - 200_000L - 5_000L - 300_000L + 100_000L, vcb.derivedVnd)
        assertEquals(200_000L + 50_000L - 20_000L, bidv.derivedVnd)
        assertEquals(0L, zalopay.derivedVnd)
        // Reported source balance is a separate observation and never feeds derived.
        assertEquals(999_999L, vcb.reportedVnd)
        assertEquals(595_000L, vcb.derivedVnd)

        // Remaining debt is derived separately and never added into account balances.
        assertEquals(200_000L, DebtCalculator.receivable(1L, entries))
        assertEquals(30_000L, DebtCalculator.payable(2L, entries))
    }

    @Test
    fun negativeDerivedBalanceRemainsValid() {
        val accounts = listOf(Account(TransactionSource.VCB, 50_000L))
        val entries = listOf(
            entry(1, TransactionSource.VCB, 80_000L, Direction.OUT, LedgerKind.DEBT_LENDING, personId = 1),
        )
        val summary = BalanceCalculator.summarize(accounts, entries, emptyList()).single()
        assertEquals(-30_000L, summary.derivedVnd)
    }
}
