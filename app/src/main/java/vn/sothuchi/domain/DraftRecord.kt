package vn.sothuchi.domain

/**
 * A stored draft row mapped to domain. Contains only derived/user-authored fields, never raw
 * notification text.
 */
data class DraftRecord(
    val id: Long,
    val source: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val balanceVnd: Long?,
    val dedupeKey: String,
    val note: String?,
    val status: DraftStatus,
)
