package vn.sothuchi.domain

/**
 * Pure balance derivation: derived = opening + sum(confirmed IN) - sum(confirmed OUT).
 * The derived balance is never stored; reported source balances are carried separately.
 */
object BalanceCalculator {
    fun deriveBalance(openingVnd: Long, entries: List<LedgerEntry>): Long {
        var total = openingVnd
        for (entry in entries) {
            total += when (entry.direction) {
                Direction.IN -> entry.amountVnd
                Direction.OUT -> -entry.amountVnd
            }
        }
        return total
    }

    fun summarize(
        accounts: List<Account>,
        entries: List<LedgerEntry>,
        reportedDrafts: List<DraftRecord>,
    ): List<AccountBalance> = accounts.map { account ->
        val ownEntries = entries.filter { it.source == account.source }
        val reported = ReportedBalanceSelector.latestFor(reportedDrafts, account.source)
        AccountBalance(
            account = account,
            derivedVnd = deriveBalance(account.openingBalanceVnd, ownEntries),
            reportedVnd = reported?.balanceVnd,
            reportedAtEpochMs = reported?.occurredAtEpochMs,
        )
    }
}
