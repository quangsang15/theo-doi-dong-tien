package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtCalculatorTest {

    private fun entry(
        id: Long,
        kind: LedgerKind,
        amount: Long,
        personId: Long? = 1L,
        direction: Direction = kind.fixedDirection ?: Direction.OUT,
    ) = LedgerEntry(
        id = id,
        source = TransactionSource.VCB,
        amountVnd = amount,
        direction = direction,
        occurredAtEpochMs = 1_000L + id,
        note = null,
        category = null,
        kind = kind,
        personId = personId,
        transferId = if (kind == LedgerKind.TRANSFER) id else null,
    )

    @Test
    fun receivableIsLendingMinusCollectAndPayableIsBorrowingMinusRepay() {
        val person = Person(1L, "Synthetic Person")
        val entries = listOf(
            entry(1, LedgerKind.DEBT_LENDING, 500_000L),
            entry(2, LedgerKind.DEBT_COLLECT, 120_000L),
            entry(3, LedgerKind.DEBT_COLLECT, 80_000L),
            entry(4, LedgerKind.DEBT_BORROWING, 300_000L),
            entry(5, LedgerKind.DEBT_REPAY, 50_000L),
        )
        assertEquals(300_000L, DebtCalculator.receivable(1L, entries))
        assertEquals(250_000L, DebtCalculator.payable(1L, entries))
        val summary = DebtCalculator.summarize(listOf(person), entries).single()
        assertEquals(1L, summary.personId)
        assertEquals("Synthetic Person", summary.name)
        assertEquals(300_000L, summary.receivableVnd)
        assertEquals(250_000L, summary.payableVnd)
    }

    @Test
    fun bothDirectionsAreKeptSeparateAndNeverNetted() {
        val entries = listOf(
            entry(1, LedgerKind.DEBT_LENDING, 700_000L, personId = 1L),
            entry(2, LedgerKind.DEBT_BORROWING, 400_000L, personId = 1L),
        )
        val summary = DebtCalculator.summarize(listOf(Person(1L, "A")), entries).single()
        assertEquals(700_000L, summary.receivableVnd)
        assertEquals(400_000L, summary.payableVnd)
    }

    @Test
    fun partialPaymentsAccumulateToZeroAndPersonsAreIndependent() {
        val persons = listOf(Person(2L, "B"), Person(1L, "A"))
        val entries = listOf(
            entry(1, LedgerKind.DEBT_LENDING, 100_000L, personId = 1L),
            entry(2, LedgerKind.DEBT_COLLECT, 40_000L, personId = 1L),
            entry(3, LedgerKind.DEBT_COLLECT, 60_000L, personId = 1L),
            entry(4, LedgerKind.DEBT_BORROWING, 90_000L, personId = 2L),
        )
        val summaries = DebtCalculator.summarize(persons, entries)
        assertEquals(listOf(1L, 2L), summaries.map { it.personId })
        assertEquals(0L, summaries[0].receivableVnd)
        assertEquals(0L, summaries[0].payableVnd)
        assertEquals(0L, summaries[1].receivableVnd)
        assertEquals(90_000L, summaries[1].payableVnd)
    }

    @Test
    fun nonDebtEntriesIncludingIncomeExpenseTransferAreIgnored() {
        val entries = listOf(
            entry(1, LedgerKind.INCOME, 900_000L, personId = null),
            entry(2, LedgerKind.EXPENSE, 100_000L, personId = null),
            entry(3, LedgerKind.TRANSFER, 200_000L, personId = null),
            entry(4, LedgerKind.DEBT_LENDING, 50_000L, personId = 1L),
        )
        assertEquals(50_000L, DebtCalculator.receivable(1L, entries))
        assertEquals(0L, DebtCalculator.payable(1L, entries))
    }

    @Test
    fun orphanPersonIsListedWithZeroRemaining() {
        val summary = DebtCalculator.summarize(listOf(Person(5L, "Orphan")), emptyList()).single()
        assertEquals(5L, summary.personId)
        assertEquals(0L, summary.receivableVnd)
        assertEquals(0L, summary.payableVnd)
    }

    @Test
    fun largeBillionsAreExact() {
        val entries = listOf(
            entry(1, LedgerKind.DEBT_LENDING, 2_500_000_000L),
            entry(2, LedgerKind.DEBT_LENDING, 3_000_000_000L),
            entry(3, LedgerKind.DEBT_COLLECT, 1_250_000_000L),
        )
        assertEquals(4_250_000_000L, DebtCalculator.receivable(1L, entries))
    }

    @Test
    fun overflowInSummarizeIsDroppedFailClosed() {
        val entries = listOf(
            entry(1, LedgerKind.DEBT_LENDING, Long.MAX_VALUE, personId = 1L),
            entry(2, LedgerKind.DEBT_LENDING, 1L, personId = 1L),
        )
        val summaries = DebtCalculator.summarize(listOf(Person(1L, "Overflow"), Person(2L, "Ok")), entries)
        assertEquals(listOf(2L), summaries.map { it.personId })
        assertTrue(summaries.single().receivableVnd == 0L)
    }
}
