package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CashflowSummaryTest {

    private fun entry(
        id: Long,
        kind: LedgerKind,
        direction: Direction,
        amount: Long,
        personId: Long? = null,
        transferId: Long? = null,
    ) = LedgerEntry(
        id = id,
        source = TransactionSource.VCB,
        amountVnd = amount,
        direction = direction,
        occurredAtEpochMs = 1_000L,
        note = null,
        category = null,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    @Test
    fun emptyLedgerHasZeroIncomeAndExpense() {
        val totals = CashflowSummary.summarize(emptyList())
        assertEquals(0L, totals.incomeVnd)
        assertEquals(0L, totals.expenseVnd)
    }

    @Test
    fun mixedLedgerCountsOnlyIncomeAndExpenseIncludingTransferFee() {
        val entries = listOf(
            entry(1, LedgerKind.INCOME, Direction.IN, 5_000_000L),
            entry(2, LedgerKind.EXPENSE, Direction.OUT, 120_000L),
            entry(3, LedgerKind.TRANSFER, Direction.OUT, 1_000_000L, transferId = 3),
            entry(4, LedgerKind.TRANSFER, Direction.IN, 1_000_000L, transferId = 3),
            entry(5, LedgerKind.EXPENSE, Direction.OUT, 2_000L, transferId = 3),
            entry(6, LedgerKind.DEBT_LENDING, Direction.OUT, 500_000L, personId = 1),
            entry(7, LedgerKind.DEBT_COLLECT, Direction.IN, 200_000L, personId = 1),
            entry(8, LedgerKind.DEBT_BORROWING, Direction.IN, 300_000L, personId = 2),
            entry(9, LedgerKind.DEBT_REPAY, Direction.OUT, 100_000L, personId = 2),
        )
        val totals = CashflowSummary.summarize(entries)
        assertEquals(5_000_000L, totals.incomeVnd)
        assertEquals(122_000L, totals.expenseVnd)
    }

    @Test
    fun transferLegsAndDebtOnlyLedgerIsNeitherIncomeNorExpense() {
        val entries = listOf(
            entry(1, LedgerKind.TRANSFER, Direction.OUT, 400_000L, transferId = 1),
            entry(2, LedgerKind.TRANSFER, Direction.IN, 400_000L, transferId = 1),
            entry(3, LedgerKind.DEBT_LENDING, Direction.OUT, 900_000L, personId = 1),
            entry(4, LedgerKind.DEBT_BORROWING, Direction.IN, 900_000L, personId = 2),
            entry(5, LedgerKind.DEBT_COLLECT, Direction.IN, 100L, personId = 1),
            entry(6, LedgerKind.DEBT_REPAY, Direction.OUT, 100L, personId = 2),
        )
        val totals = CashflowSummary.summarize(entries)
        assertEquals(0L, totals.incomeVnd)
        assertEquals(0L, totals.expenseVnd)
    }

    @Test
    fun largeBillionsAreSummedExactly() {
        val entries = listOf(
            entry(1, LedgerKind.INCOME, Direction.IN, 2_500_000_000L),
            entry(2, LedgerKind.INCOME, Direction.IN, 3_000_000_000L),
            entry(3, LedgerKind.EXPENSE, Direction.OUT, 1_250_000_000L),
        )
        val totals = CashflowSummary.summarize(entries)
        assertEquals(5_500_000_000L, totals.incomeVnd)
        assertEquals(1_250_000_000L, totals.expenseVnd)
    }
}
