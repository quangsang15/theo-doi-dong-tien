package vn.sothuchi.domain

data class ReportedBalance(
    val balanceVnd: Long,
    val occurredAtEpochMs: Long,
)

/**
 * Selects the latest stored source-reported balance for a source: the newest draft row (any
 * status) with a non-null balance, ordered by (occurredAtEpochMs, id). This is a read-only
 * observation and never feeds [BalanceCalculator].
 */
object ReportedBalanceSelector {
    fun latestFor(drafts: List<DraftRecord>, source: TransactionSource): ReportedBalance? {
        val latest = drafts
            .filter { it.source == source && it.balanceVnd != null }
            .maxWithOrNull(compareBy<DraftRecord> { it.occurredAtEpochMs }.thenBy { it.id })
            ?: return null
        val balance = latest.balanceVnd ?: return null
        return ReportedBalance(
            balanceVnd = balance,
            occurredAtEpochMs = latest.occurredAtEpochMs,
        )
    }
}
