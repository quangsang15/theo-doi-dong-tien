package vn.sothuchi.domain

/**
 * A parsed draft candidate. Contains only derived fields, never raw notification text.
 */
data class Draft(
    val source: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val balanceVnd: Long?,
    val dedupeKey: String,
)
