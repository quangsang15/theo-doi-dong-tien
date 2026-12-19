package vn.sothuchi.domain

/**
 * A confirmed ledger posting. Only confirmed postings exist in the ledger. [category] is a
 * fixed basic category key or null for legacy/uncategorized rows. D3 rows carry [kind] and,
 * depending on the kind, a [personId] (debt postings) or [transferId] (transfer legs and fee).
 * Defaults keep legacy IN/OUT fixtures semantically INCOME/EXPENSE.
 */
data class LedgerEntry(
    val id: Long,
    val source: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val note: String?,
    val category: BasicCategory? = null,
    val kind: LedgerKind = LedgerKind.legacyKindFor(direction),
    val personId: Long? = null,
    val transferId: Long? = null,
)
