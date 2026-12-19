package vn.sothuchi.domain

/**
 * Full snapshot of a ledger row (source referenced instead of DB account id) used by edit/delete
 * flows and single-level undo restore. Includes D3 kind/personId/transferId.
 */
data class LedgerStoredEntry(
    val id: Long,
    val source: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val note: String?,
    val category: BasicCategory?,
    val draftId: Long?,
    val kind: LedgerKind = LedgerKind.legacyKindFor(direction),
    val personId: Long? = null,
    val transferId: Long? = null,
)
