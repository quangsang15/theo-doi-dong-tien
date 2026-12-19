package vn.sothuchi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.TransactionSource

class LedgerReadRepositoryTest {

    private class FakeAccountDao(initial: List<AccountEntity>) : AccountDao {
        val state = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<AccountEntity>> = state
        override suspend fun insertExact(account: AccountEntity): Long = account.id
        override suspend fun readAll(): List<AccountEntity> = state.value.sortedBy { it.id }
        override suspend fun deleteAll(): Int = state.value.size
        override suspend fun findById(id: Long): AccountEntity? = state.value.firstOrNull { it.id == id }
        override suspend fun findBySourceKey(sourceKey: String): AccountEntity? =
            state.value.firstOrNull { it.sourceKey == sourceKey }
        override suspend fun updateOpeningBalance(sourceKey: String, openingBalanceVnd: Long): Int = 0
    }

    private class FakeLedgerDao(initial: List<LedgerRow>) : LedgerDao {
        val state = MutableStateFlow(initial)
        override suspend fun insert(entry: LedgerEntryEntity): Long = 0L
        override suspend fun insertExact(entry: LedgerEntryEntity): Long = 0L
        override suspend fun insertAllExact(entries: List<LedgerEntryEntity>): List<Long> = emptyList()
        override suspend fun findById(id: Long): LedgerEntryEntity? = null
        override suspend fun findByDraftId(draftId: Long): LedgerEntryEntity? = null
        override suspend fun updateFields(
            id: Long,
            accountId: Long,
            amountVnd: Long,
            direction: String,
            kind: String,
            occurredAtEpochMs: Long,
            note: String?,
            category: String?,
        ): Int = 0
        override suspend fun deleteById(id: Long): Int = 0
        override suspend fun deleteRawById(id: Long): Int = 0
        override suspend fun deleteRawByIds(ids: List<Long>): Int = 0
        override suspend fun setTransferAnchorId(anchorId: Long): Int = 0
        override suspend fun readAllForPerson(personId: Long): List<LedgerEntryEntity> = emptyList()
        override suspend fun readTransferGroup(transferId: Long): List<LedgerEntryEntity> = emptyList()
        override suspend fun deleteAll(): Int = 0
        override suspend fun readAll(): List<LedgerEntryEntity> = emptyList()
        override fun observeWithSource(): Flow<List<LedgerRow>> = state
    }

    private class FakePersonDao(initial: List<PersonEntity> = emptyList()) : PersonDao {
        val state = MutableStateFlow(initial)
        override suspend fun insert(person: PersonEntity): Long = 0L
        override suspend fun insertExact(person: PersonEntity): Long = 0L
        override suspend fun insertAllExact(persons: List<PersonEntity>): List<Long> = emptyList()
        override suspend fun findById(id: Long): PersonEntity? = state.value.firstOrNull { it.id == id }
        override suspend fun findByName(name: String): PersonEntity? = state.value.firstOrNull { it.name == name }
        override suspend fun readAll(): List<PersonEntity> = state.value.sortedBy { it.id }
        override fun observeAll(): Flow<List<PersonEntity>> = state
        override suspend fun deleteAll(): Int = 0
    }

    private class FakeDraftDao(initial: List<DraftEntity>) : DraftDao {
        val state = MutableStateFlow(initial)
        override suspend fun insert(draft: DraftEntity): Long = 0L
        override suspend fun insertExact(draft: DraftEntity): Long = 0L
        override suspend fun insertAllExact(drafts: List<DraftEntity>): List<Long> = emptyList()
        override fun observeInbox(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.status == DraftStatus.DRAFT.name } }
        override fun observeSkipped(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.status == DraftStatus.SKIPPED.name } }
        override suspend fun findById(id: Long): DraftEntity? = state.value.firstOrNull { it.id == id }
        override suspend fun readAll(): List<DraftEntity> = state.value.sortedBy { it.id }
        override suspend fun deleteAll(): Int = 0
        override suspend fun markConfirmed(id: Long, direction: String, note: String?): Int = 0
        override suspend fun markSkipped(id: Long): Int = 0
        override suspend fun markSkippedFromConfirmed(id: Long): Int = 0
        override suspend fun markConfirmedFromSkipped(id: Long): Int = 0
        override suspend fun restoreSkippedToDraft(id: Long): Int = 0
        override suspend fun updateDraftFields(
            id: Long,
            amountVnd: Long,
            direction: String,
            note: String?,
        ): Int = 0
        override suspend fun deleteDraft(id: Long): Int = 0
        override fun observeReportedCandidates(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.balanceVnd != null } }
    }

    private fun draftEntity(
        id: Long,
        source: String = "VCB",
        direction: String = "OUT",
        status: String = "DRAFT",
        balanceVnd: Long? = null,
        occurredAtEpochMs: Long = 1_000L,
        note: String? = null,
    ) = DraftEntity(
        id = id,
        source = source,
        amountVnd = 50_000L,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = "syn-$id",
        note = note,
        status = status,
    )

    @Test
    fun mixedStatesFeedInboxBalanceAndHistoryFromTheRightSources() = runBlocking {
        val accounts = listOf(
            AccountEntity(id = 1L, sourceKey = "VCB", openingBalanceVnd = 1_000_000L),
            AccountEntity(id = 2L, sourceKey = "BIDV", openingBalanceVnd = 0L),
            AccountEntity(id = 3L, sourceKey = "ZALOPAY", openingBalanceVnd = 0L),
        )
        val ledger = listOf(
            LedgerRow(1L, "VCB", 120_000L, "OUT", 2_000L, "syn note"),
            LedgerRow(2L, "BIDV", 500_000L, "IN", 1_500L, null),
        )
        val drafts = listOf(
            draftEntity(id = 10, source = "VCB", status = "SKIPPED", balanceVnd = 777_000L, occurredAtEpochMs = 5_000L),
            draftEntity(id = 11, source = "VCB", status = "CONFIRMED", balanceVnd = 111_000L, occurredAtEpochMs = 4_000L),
            draftEntity(id = 12, source = "ZALOPAY", status = "DRAFT", balanceVnd = 333_000L, occurredAtEpochMs = 3_000L),
        )
        val accountDao = FakeAccountDao(accounts)
        val ledgerDao = FakeLedgerDao(ledger)
        val draftDao = FakeDraftDao(drafts)
        val readRepository = LedgerReadRepository(accountDao, ledgerDao, draftDao, FakePersonDao())
        val draftRepository = DraftRepository(draftDao)

        val inbox = draftRepository.observeInbox().first()
        assertEquals(listOf(12L), inbox.map { it.id })
        assertEquals(DraftStatus.DRAFT, inbox.single().status)

        val history = readRepository.observeHistory().first()
        assertEquals(listOf(1L, 2L), history.map { it.id })
        assertEquals(Direction.OUT, history[0].direction)
        assertEquals("syn note", history[0].note)
        assertEquals(Direction.IN, history[1].direction)
        assertNull(history[1].note)

        val balances = readRepository.observeAccountBalances().first().associateBy { it.account.source }
        val vcb = balances.getValue(TransactionSource.VCB)
        assertEquals(880_000L, vcb.derivedVnd)
        assertEquals(777_000L, vcb.reportedVnd)
        assertEquals(5_000L, vcb.reportedAtEpochMs)

        val bidv = balances.getValue(TransactionSource.BIDV)
        assertEquals(500_000L, bidv.derivedVnd)
        assertNull(bidv.reportedVnd)

        val zalo = balances.getValue(TransactionSource.ZALOPAY)
        assertEquals(0L, zalo.derivedVnd)
        assertEquals(333_000L, zalo.reportedVnd)
    }

    @Test
    fun unknownRowsAreDroppedFailClosedFromAllReads() = runBlocking {
        val accountDao = FakeAccountDao(
            listOf(
                AccountEntity(id = 1L, sourceKey = "VCB", openingBalanceVnd = 100L),
                AccountEntity(id = 2L, sourceKey = "UNKNOWN", openingBalanceVnd = 999L),
            ),
        )
        val ledgerDao = FakeLedgerDao(
            listOf(
                LedgerRow(1L, "VCB", 50L, "OUT", 1_000L, null),
                LedgerRow(2L, "UNKNOWN", 70L, "IN", 2_000L, null),
                LedgerRow(3L, "VCB", 80L, "SIDEWAYS", 3_000L, null),
            ),
        )
        val draftDao = FakeDraftDao(
            listOf(
                draftEntity(id = 1, source = "VCB", status = "WEIRD", balanceVnd = 500L),
                draftEntity(id = 2, source = "VCB", status = "DRAFT", balanceVnd = 900L, occurredAtEpochMs = 2_000L),
            ),
        )
        val readRepository = LedgerReadRepository(accountDao, ledgerDao, draftDao, FakePersonDao())

        val history = readRepository.observeHistory().first()
        assertEquals(listOf(1L), history.map { it.id })

        val balances = readRepository.observeAccountBalances().first()
        assertEquals(1, balances.size)
        val vcb = balances.single()
        assertEquals(TransactionSource.VCB, vcb.account.source)
        assertEquals(50L, vcb.derivedVnd)
        assertEquals(900L, vcb.reportedVnd)
        assertTrue(readRepository.observeReportedCandidates().first().none { it.status == DraftStatus.DRAFT && it.id == 1L })
    }

    @Test
    fun personsAndDebtSummariesAreDerivedFromPersonsAndConfirmedLedgerOnly() = runBlocking {
        val accountDao = FakeAccountDao(
            listOf(
                AccountEntity(id = 1L, sourceKey = "VCB", openingBalanceVnd = 1_000_000L),
                AccountEntity(id = 2L, sourceKey = "BIDV", openingBalanceVnd = 0L),
                AccountEntity(id = 3L, sourceKey = "ZALOPAY", openingBalanceVnd = 0L),
            ),
        )
        val ledgerDao = FakeLedgerDao(
            listOf(
                LedgerRow(1L, "VCB", 100_000L, "OUT", 1_000L, null, kind = "DEBT_LENDING", personId = 1L),
                LedgerRow(2L, "VCB", 40_000L, "IN", 2_000L, null, kind = "DEBT_COLLECT", personId = 1L),
                LedgerRow(3L, "BIDV", 70_000L, "IN", 3_000L, null, kind = "DEBT_BORROWING", personId = 2L),
                LedgerRow(4L, "VCB", 20_000L, "OUT", 4_000L, null, kind = "TRANSFER", transferId = 4L),
                LedgerRow(5L, "BIDV", 20_000L, "IN", 4_000L, null, kind = "TRANSFER", transferId = 4L),
                LedgerRow(6L, "VCB", 1_000L, "OUT", 4_000L, null, kind = "EXPENSE", transferId = 4L),
                LedgerRow(7L, "VCB", 999_000L, "OUT", 5_000L, null, kind = "UNKNOWN_KIND"),
                LedgerRow(8L, "VCB", 888_000L, "OUT", 6_000L, null, kind = "DEBT_LENDING", personId = null),
            ),
        )
        val draftDao = FakeDraftDao(
            listOf(
                draftEntity(id = 1, source = "VCB", status = "DRAFT", balanceVnd = 555_000L, occurredAtEpochMs = 5_000L),
            ),
        )
        val personDao = FakePersonDao(
            listOf(
                PersonEntity(id = 2L, name = "Person Two"),
                PersonEntity(id = 1L, name = "Person One"),
                PersonEntity(id = 3L, name = " bad name "),
            ),
        )
        val readRepository = LedgerReadRepository(accountDao, ledgerDao, draftDao, personDao)

        val persons = readRepository.observePersons().first()
        assertEquals(listOf("Person Two", "Person One"), persons.map { it.name })

        val summaries = readRepository.observeDebtSummaries().first()
        assertEquals(listOf(1L, 2L), summaries.map { it.personId })
        assertEquals(60_000L, summaries[0].receivableVnd)
        assertEquals(0L, summaries[0].payableVnd)
        assertEquals(0L, summaries[1].receivableVnd)
        assertEquals(70_000L, summaries[1].payableVnd)

        val history = readRepository.observeHistory().first()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), history.map { it.id }.sorted())
        assertEquals(LedgerKind.DEBT_LENDING, history.first { it.id == 1L }.kind)
        assertEquals(LedgerKind.TRANSFER, history.first { it.id == 4L }.kind)

        val balances = readRepository.observeAccountBalances().first().associateBy { it.account.source }
        assertEquals(1_000_000L - 100_000L + 40_000L - 20_000L - 1_000L, balances.getValue(TransactionSource.VCB).derivedVnd)
        assertEquals(70_000L + 20_000L, balances.getValue(TransactionSource.BIDV).derivedVnd)
        assertEquals(555_000L, balances.getValue(TransactionSource.VCB).reportedVnd)
    }
}
