package vn.sothuchi.domain

data class CashflowTotals(
    val incomeVnd: Long,
    val expenseVnd: Long,
)

/**
 * Pure income/expense classification (internal/transfer/debt postings are excluded): only kind
 * INCOME counts as income and only kind EXPENSE counts as expense (a transfer fee is an EXPENSE row, so it is included
 * once). TRANSFER legs and all DEBT_* postings are excluded. No totals UI is added.
 */
object CashflowSummary {
    fun summarize(entries: List<LedgerEntry>): CashflowTotals {
        var income = 0L
        var expense = 0L
        for (entry in entries) {
            when (entry.kind) {
                LedgerKind.INCOME -> income = Math.addExact(income, entry.amountVnd)
                LedgerKind.EXPENSE -> expense = Math.addExact(expense, entry.amountVnd)
                else -> Unit
            }
        }
        return CashflowTotals(incomeVnd = income, expenseVnd = expense)
    }
}
