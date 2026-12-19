package vn.sothuchi.domain

/**
 * Derived debt position per person; both directions are always kept separate (never netted).
 */
data class PersonDebt(
    val personId: Long,
    val name: String,
    val receivableVnd: Long,
    val payableVnd: Long,
)

/**
 * Pure debt derivation over confirmed ledger entries (drafts are not part of the ledger):
 * receivable = sum(DEBT_LENDING) - sum(DEBT_COLLECT); payable = sum(DEBT_BORROWING) -
 * sum(DEBT_REPAY). Sums are overflow-safe ([Math.addExact]/[Math.subtractExact]).
 */
object DebtCalculator {
    fun receivable(personId: Long, entries: List<LedgerEntry>): Long {
        var total = 0L
        for (entry in entries) {
            if (entry.personId != personId) continue
            when (entry.kind) {
                LedgerKind.DEBT_LENDING -> total = Math.addExact(total, entry.amountVnd)
                LedgerKind.DEBT_COLLECT -> total = Math.subtractExact(total, entry.amountVnd)
                else -> Unit
            }
        }
        return total
    }

    fun payable(personId: Long, entries: List<LedgerEntry>): Long {
        var total = 0L
        for (entry in entries) {
            if (entry.personId != personId) continue
            when (entry.kind) {
                LedgerKind.DEBT_BORROWING -> total = Math.addExact(total, entry.amountVnd)
                LedgerKind.DEBT_REPAY -> total = Math.subtractExact(total, entry.amountVnd)
                else -> Unit
            }
        }
        return total
    }

    /**
     * Returns one [PersonDebt] per person sorted by id. If overflow occurs for a corrupt person
     * the row is omitted fail-closed rather than showing a wrapped value.
     */
    fun summarize(persons: List<Person>, entries: List<LedgerEntry>): List<PersonDebt> =
        persons.sortedBy { it.id }.mapNotNull { person ->
            try {
                PersonDebt(
                    personId = person.id,
                    name = person.name,
                    receivableVnd = receivable(person.id, entries),
                    payableVnd = payable(person.id, entries),
                )
            } catch (_: ArithmeticException) {
                null
            }
        }
}
