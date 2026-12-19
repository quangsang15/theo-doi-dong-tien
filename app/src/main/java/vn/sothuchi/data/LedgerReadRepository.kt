package vn.sothuchi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import vn.sothuchi.domain.Account
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.BalanceCalculator
import vn.sothuchi.domain.DebtCalculator
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.Person
import vn.sothuchi.domain.PersonDebt

/**
 * Read-only queries for the Số dư, Lịch sử and Nợ tabs. Values are derived from accounts and
 * confirmed ledger rows only; reported source balances are carried separately.
 */
class LedgerReadRepository(
    private val accountDao: AccountDao,
    private val ledgerDao: LedgerDao,
    private val draftDao: DraftDao,
    private val personDao: PersonDao,
) {
    fun observeAccounts(): Flow<List<Account>> =
        accountDao.observeAll().map { rows -> rows.mapNotNull { it.toDomain() } }

    fun observeHistory(): Flow<List<LedgerEntry>> =
        ledgerDao.observeWithSource().map { rows -> rows.mapNotNull { it.toDomain() } }

    fun observeReportedCandidates(): Flow<List<DraftRecord>> =
        draftDao.observeReportedCandidates().map { rows -> rows.mapNotNull { it.toRecord() } }

    fun observePersons(): Flow<List<Person>> =
        personDao.observeAll().map { rows -> rows.mapNotNull { it.toDomain() } }

    fun observeDebtSummaries(): Flow<List<PersonDebt>> =
        combine(observePersons(), observeHistory()) { persons, history ->
            DebtCalculator.summarize(persons, history)
        }

    fun observeAccountBalances(): Flow<List<AccountBalance>> =
        combine(
            observeAccounts(),
            observeHistory(),
            observeReportedCandidates(),
        ) { accounts, history, candidates ->
            BalanceCalculator.summarize(accounts, history, candidates)
        }
}
