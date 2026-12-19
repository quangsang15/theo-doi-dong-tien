package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LedgerRepositoryD3GuardTest {

    private class GuardFakeStore : LedgerStore {
        val accounts = LinkedHashMap<TransactionSource, Account>()
        val ledger = LinkedHashMap<Long, LedgerStoredEntry>()
        var mutationCalls = 0
        var transactionCount = 0

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            transactionCount++
            return block()
        }

        override suspend fun findDraft(draftId: Long): DraftRecord? = null
        override suspend fun findAccount(source: TransactionSource): Account? = accounts[source]
        override suspend fun ledgerExistsForDraft(draftId: Long): Boolean = false
        override suspend fun insertLedger(
            draftId: Long,
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
        ): Long = throw UnsupportedOperationException()

        override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int = 0
        override suspend fun markDraftSkipped(draftId: Long): Int = 0
        override suspend fun updateOpeningBalance(source: TransactionSource, openingBalanceVnd: Long): Int = 0
        override suspend fun insertManualLedger(
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
            category: BasicCategory,
        ): Long = throw UnsupportedOperationException()

        override suspend fun findLedgerById(id: Long): LedgerStoredEntry? = ledger[id]

        override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long = throw UnsupportedOperationException()

        override suspend fun updateLedger(
            id: Long,
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
            category: BasicCategory?,
        ): Int {
            mutationCalls++
            val current = ledger[id] ?: return 0
            if (!current.kind.isEditableByGeneric || current.transferId != null) return 0
            ledger[id] = current.copy(
                source = source,
                amountVnd = amountVnd,
                direction = direction,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                category = category,
                kind = LedgerKind.legacyKindFor(direction),
            )
            return 1
        }

        override suspend fun deleteLedgerById(id: Long): Int {
            mutationCalls++
            val current = ledger[id] ?: return 0
            if (!current.kind.isEditableByGeneric || current.transferId != null) return 0
            ledger.remove(id)
            return 1
        }

        override suspend fun updateDraftFields(id: Long, amountVnd: Long, direction: Direction, note: String?): Int = 0
        override suspend fun deleteDraftById(id: Long): Int = 0
        override suspend fun insertDraftExact(record: DraftRecord): Long = throw UnsupportedOperationException()
        override suspend fun restoreSkippedToDraft(id: Long): Int = 0
        override suspend fun markSkippedFromConfirmed(id: Long): Int = 0
        override suspend fun markConfirmedFromSkipped(id: Long): Int = 0
    }

    private fun stored(
        id: Long,
        kind: LedgerKind,
        direction: Direction,
        transferId: Long? = null,
        personId: Long? = null,
    ) = LedgerStoredEntry(
        id = id,
        source = TransactionSource.VCB,
        amountVnd = 50_000L,
        direction = direction,
        occurredAtEpochMs = 1_000L,
        note = null,
        category = null,
        draftId = null,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    @Test
    fun genericEditAndDeleteRejectEveryD3RowWithoutMutation() = runBlocking {
        val d3Rows = listOf(
            stored(10L, LedgerKind.TRANSFER, Direction.OUT, transferId = 10L),
            stored(11L, LedgerKind.TRANSFER, Direction.IN, transferId = 10L),
            stored(12L, LedgerKind.EXPENSE, Direction.OUT, transferId = 10L),
            stored(13L, LedgerKind.DEBT_LENDING, Direction.OUT, personId = 1L),
            stored(14L, LedgerKind.DEBT_BORROWING, Direction.IN, personId = 1L),
            stored(15L, LedgerKind.DEBT_COLLECT, Direction.IN, personId = 1L),
            stored(16L, LedgerKind.DEBT_REPAY, Direction.OUT, personId = 1L),
        )
        for (row in d3Rows) {
            val store = GuardFakeStore()
            store.accounts[TransactionSource.VCB] = Account(TransactionSource.VCB, 0L)
            store.ledger[row.id] = row
            val repository = LedgerRepository(store)

            val editResult = repository.editLedgerEntry(
                id = row.id,
                source = TransactionSource.BIDV,
                direction = Direction.IN,
                category = BasicCategory.OTHER,
                amountVnd = 999L,
                rawNote = "changed",
                occurredAtEpochMs = 2_000L,
            )
            assertEquals("kind=${row.kind}", EditLedgerResult.Rejected(LedgerMutationRejection.UNSUPPORTED_KIND), editResult)
            assertEquals(row, store.ledger[row.id])

            val deleteResult = repository.deleteLedgerEntry(row.id)
            assertEquals("kind=${row.kind}", DeleteLedgerResult.Rejected(LedgerMutationRejection.UNSUPPORTED_KIND), deleteResult)
            assertEquals(row, store.ledger[row.id])
            assertEquals(0, store.mutationCalls)
            assertEquals(2, store.transactionCount)
        }
    }

    @Test
    fun genericEditAndDeleteStillWorkForPlainIncomeAndExpenseWithoutTransfer() = runBlocking {
        val store = GuardFakeStore()
        store.accounts[TransactionSource.VCB] = Account(TransactionSource.VCB, 0L)
        store.accounts[TransactionSource.BIDV] = Account(TransactionSource.BIDV, 0L)
        val income = stored(20L, LedgerKind.INCOME, Direction.IN)
        val expense = stored(21L, LedgerKind.EXPENSE, Direction.OUT)
        store.ledger[20L] = income
        store.ledger[21L] = expense
        val repository = LedgerRepository(store)

        val edited = repository.editLedgerEntry(
            id = 20L,
            source = TransactionSource.BIDV,
            direction = Direction.OUT,
            category = BasicCategory.FOOD,
            amountVnd = 77_000L,
            rawNote = "syn",
            occurredAtEpochMs = 9_000L,
        )
        assertNotNull(edited as? EditLedgerResult.Edited)
        val updated = store.ledger.getValue(20L)
        assertEquals(LedgerKind.EXPENSE, updated.kind)
        assertEquals(Direction.OUT, updated.direction)
        assertEquals(77_000L, updated.amountVnd)

        val deleted = repository.deleteLedgerEntry(21L)
        assertEquals(DeleteLedgerResult.Deleted(expense), deleted)
        assertEquals(null, store.ledger[21L])
    }
}
