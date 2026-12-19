package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerRepositoryTest {

    private data class StoredLedgerRow(
        val id: Long,
        val draftId: Long?,
        val source: TransactionSource,
        val amountVnd: Long,
        val direction: Direction,
        val occurredAtEpochMs: Long,
        val note: String?,
        val category: BasicCategory? = null,
    ) {
        fun toStored() = LedgerStoredEntry(
            id = id,
            source = source,
            amountVnd = amountVnd,
            direction = direction,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = category,
            draftId = draftId,
        )
    }

    private class FakeLedgerStore : LedgerStore {
        val drafts = LinkedHashMap<Long, DraftRecord>()
        val accounts = LinkedHashMap<TransactionSource, Account>()
        val ledger = ArrayList<StoredLedgerRow>()
        var nextLedgerId = 1L
        var transactionCount = 0
        var failInsert = false
        var markConfirmedRows: Int? = null
        var markSkippedRows: Int? = null
        var updateOpeningRows: Int? = null
        var ledgerExistsThrows = false

        fun seedAccounts() {
            TransactionSource.entries.forEach { source ->
                accounts[source] = Account(source, 0L)
            }
        }

        fun putDraft(record: DraftRecord) {
            drafts[record.id] = record
        }

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            transactionCount++
            val draftsBackup = LinkedHashMap(drafts)
            val accountsBackup = LinkedHashMap(accounts)
            val ledgerBackup = ArrayList(ledger)
            val nextIdBackup = nextLedgerId
            try {
                return block()
            } catch (error: Exception) {
                drafts.clear()
                drafts.putAll(draftsBackup)
                accounts.clear()
                accounts.putAll(accountsBackup)
                ledger.clear()
                ledger.addAll(ledgerBackup)
                nextLedgerId = nextIdBackup
                throw error
            }
        }

        override suspend fun findDraft(draftId: Long): DraftRecord? = drafts[draftId]

        override suspend fun findAccount(source: TransactionSource): Account? = accounts[source]

        override suspend fun ledgerExistsForDraft(draftId: Long): Boolean {
            if (ledgerExistsThrows) throw IllegalStateException("synthetic")
            return ledger.any { it.draftId == draftId }
        }

        override suspend fun insertLedger(
            draftId: Long,
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
        ): Long {
            if (failInsert) throw IllegalStateException("synthetic insert failure")
            if (ledger.any { it.draftId == draftId }) {
                throw IllegalStateException("synthetic unique draftId conflict")
            }
            val id = nextLedgerId++
            ledger.add(
                StoredLedgerRow(
                    id = id,
                    draftId = draftId,
                    source = source,
                    amountVnd = amountVnd,
                    direction = direction,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                ),
            )
            return id
        }

        override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int {
            markConfirmedRows?.let { return it }
            val current = drafts[draftId] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[draftId] = current.copy(
                direction = direction,
                note = note,
                status = DraftStatus.CONFIRMED,
            )
            return 1
        }

        override suspend fun markDraftSkipped(draftId: Long): Int {
            markSkippedRows?.let { return it }
            val current = drafts[draftId] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[draftId] = current.copy(status = DraftStatus.SKIPPED)
            return 1
        }

        override suspend fun updateOpeningBalance(source: TransactionSource, openingBalanceVnd: Long): Int {
            updateOpeningRows?.let { return it }
            val current = accounts[source] ?: return 0
            accounts[source] = current.copy(openingBalanceVnd = openingBalanceVnd)
            return 1
        }

        override suspend fun insertManualLedger(
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
            category: BasicCategory,
        ): Long {
            if (failInsert) throw IllegalStateException("synthetic insert failure")
            val id = nextLedgerId++
            ledger.add(
                StoredLedgerRow(
                    id = id,
                    draftId = null,
                    source = source,
                    amountVnd = amountVnd,
                    direction = direction,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                    category = category,
                ),
            )
            return id
        }

        override suspend fun findLedgerById(id: Long): LedgerStoredEntry? =
            ledger.firstOrNull { it.id == id }?.toStored()

        override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long {
            if (entry.id <= 0L) throw IllegalStateException("synthetic invalid id")
            if (ledger.any { it.id == entry.id }) throw IllegalStateException("synthetic duplicate id")
            if (entry.draftId != null && ledger.any { it.draftId == entry.draftId }) {
                throw IllegalStateException("synthetic unique draftId conflict")
            }
            ledger.add(
                StoredLedgerRow(
                    id = entry.id,
                    draftId = entry.draftId,
                    source = entry.source,
                    amountVnd = entry.amountVnd,
                    direction = entry.direction,
                    occurredAtEpochMs = entry.occurredAtEpochMs,
                    note = entry.note,
                    category = entry.category,
                ),
            )
            return entry.id
        }

        override suspend fun updateLedger(
            id: Long,
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
            category: BasicCategory?,
        ): Int {
            val index = ledger.indexOfFirst { it.id == id }
            if (index < 0) return 0
            ledger[index] = ledger[index].copy(
                source = source,
                amountVnd = amountVnd,
                direction = direction,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                category = category,
            )
            return 1
        }

        override suspend fun deleteLedgerById(id: Long): Int {
            val index = ledger.indexOfFirst { it.id == id }
            if (index < 0) return 0
            ledger.removeAt(index)
            return 1
        }

        override suspend fun updateDraftFields(
            id: Long,
            amountVnd: Long,
            direction: Direction,
            note: String?,
        ): Int {
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[id] = current.copy(amountVnd = amountVnd, direction = direction, note = note)
            return 1
        }

        override suspend fun deleteDraftById(id: Long): Int {
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts.remove(id)
            return 1
        }

        override suspend fun insertDraftExact(record: DraftRecord): Long {
            if (record.id <= 0L) throw IllegalStateException()
            if (drafts.containsKey(record.id) || drafts.values.any { it.dedupeKey == record.dedupeKey }) {
                throw IllegalStateException("synthetic unique conflict")
            }
            drafts[record.id] = record
            return record.id
        }

        override suspend fun restoreSkippedToDraft(id: Long): Int {
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.SKIPPED) return 0
            drafts[id] = current.copy(status = DraftStatus.DRAFT)
            return 1
        }

        override suspend fun markSkippedFromConfirmed(id: Long): Int {
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.CONFIRMED) return 0
            drafts[id] = current.copy(status = DraftStatus.SKIPPED)
            return 1
        }

        override suspend fun markConfirmedFromSkipped(id: Long): Int {
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.SKIPPED) return 0
            drafts[id] = current.copy(status = DraftStatus.CONFIRMED)
            return 1
        }
    }

    private fun draftRecord(
        id: Long = 1L,
        source: TransactionSource = TransactionSource.VCB,
        amountVnd: Long = 120_000L,
        direction: Direction = Direction.OUT,
        occurredAtEpochMs: Long = 1_700_000_000_000L,
        balanceVnd: Long? = 1_000_000L,
        note: String? = null,
        status: DraftStatus = DraftStatus.DRAFT,
    ) = DraftRecord(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = "syn-dedupe-$id",
        note = note,
        status = status,
    )

    private fun newStore(): FakeLedgerStore = FakeLedgerStore().apply { seedAccounts() }

    @Test
    fun confirmDraftPostsOneLedgerEntryAndMarksDraftConfirmed() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "Luong")

        assertTrue(result is ConfirmResult.Posted)
        assertEquals(1, store.ledger.size)
        val row = store.ledger.single()
        assertEquals(1L, row.draftId)
        assertEquals(TransactionSource.VCB, row.source)
        assertEquals(120_000L, row.amountVnd)
        assertEquals(Direction.IN, row.direction)
        assertEquals(1_700_000_000_000L, row.occurredAtEpochMs)
        assertEquals("Luong", row.note)
        val stored = store.drafts.getValue(1L)
        assertEquals(DraftStatus.CONFIRMED, stored.status)
        assertEquals(Direction.IN, stored.direction)
        assertEquals("Luong", stored.note)
        assertEquals(1, store.transactionCount)
    }

    @Test
    fun confirmOverridesParsedDirectionAndNormalizesNote() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(direction = Direction.OUT))
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "  an \n uong  ")

        assertTrue(result is ConfirmResult.Posted)
        assertEquals(Direction.IN, store.ledger.single().direction)
        assertEquals("an uong", store.ledger.single().note)
        assertEquals(Direction.IN, store.drafts.getValue(1L).direction)
    }

    @Test
    fun confirmWithBlankNoteStoresNull() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(note = "old"))
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.OUT, "   ")

        assertTrue(result is ConfirmResult.Posted)
        assertNull(store.ledger.single().note)
        assertNull(store.drafts.getValue(1L).note)
    }

    @Test
    fun repeatedConfirmIsIdempotentAndIgnoresNewArguments() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val first = repository.confirmDraft(1L, Direction.IN, "Luong")
        val second = repository.confirmDraft(1L, Direction.OUT, "Khac")
        val third = repository.confirmDraft(1L, Direction.OUT, null)

        assertTrue(first is ConfirmResult.Posted)
        assertEquals(ConfirmResult.AlreadyConfirmed, second)
        assertEquals(ConfirmResult.AlreadyConfirmed, third)
        assertEquals(1, store.ledger.size)
        val row = store.ledger.single()
        assertEquals(Direction.IN, row.direction)
        assertEquals("Luong", row.note)
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)
        assertEquals("Luong", store.drafts.getValue(1L).note)
    }

    @Test
    fun confirmOnSkippedDraftIsRejectedAndPostsNothing() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(status = DraftStatus.SKIPPED))
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "x")

        assertEquals(ConfirmResult.Rejected(ConfirmRejection.SKIPPED), result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
    }

    @Test
    fun confirmOnMissingDraftIsRejected() = runBlocking {
        val store = newStore()
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(99L, Direction.IN, null)

        assertEquals(ConfirmResult.Rejected(ConfirmRejection.NOT_FOUND), result)
        assertTrue(store.ledger.isEmpty())
    }

    @Test
    fun confirmWithNonPositiveAmountIsRejected() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(amountVnd = 0L))
        store.putDraft(draftRecord(id = 2L, amountVnd = -5L))
        val repository = LedgerRepository(store)

        assertEquals(
            ConfirmResult.Rejected(ConfirmRejection.INVALID_AMOUNT),
            repository.confirmDraft(1L, Direction.IN, null),
        )
        assertEquals(
            ConfirmResult.Rejected(ConfirmRejection.INVALID_AMOUNT),
            repository.confirmDraft(2L, Direction.IN, null),
        )
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
    }

    @Test
    fun confirmWithTooLongNoteIsRejectedWithoutWrites() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "a".repeat(121))

        assertEquals(ConfirmResult.Rejected(ConfirmRejection.INVALID_NOTE), result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertNull(store.drafts.getValue(1L).note)
    }

    @Test
    fun confirmWithControlCharacterNoteIsRejectedWithoutWrites() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "bad\u0000note")

        assertEquals(ConfirmResult.Rejected(ConfirmRejection.INVALID_NOTE), result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
    }

    @Test
    fun confirmWithMissingAccountIsRejected() = runBlocking {
        val store = FakeLedgerStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "ok")

        assertEquals(ConfirmResult.Rejected(ConfirmRejection.MISSING_ACCOUNT), result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
    }

    @Test
    fun distinctDraftsWithSameAmountAndTimeBothPost() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(id = 1L))
        store.putDraft(draftRecord(id = 2L))
        val repository = LedgerRepository(store)

        assertTrue(repository.confirmDraft(1L, Direction.OUT, null) is ConfirmResult.Posted)
        assertTrue(repository.confirmDraft(2L, Direction.OUT, null) is ConfirmResult.Posted)

        assertEquals(2, store.ledger.size)
        assertEquals(listOf(1L, 2L), store.ledger.map { it.draftId })
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(2L).status)
    }

    @Test
    fun uniqueDraftIdConflictResolvesToAlreadyConfirmedWithoutPartialWrite() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(id = 1L, status = DraftStatus.DRAFT))
        store.ledger.add(
            StoredLedgerRow(
                id = 50L,
                draftId = 1L,
                source = TransactionSource.VCB,
                amountVnd = 120_000L,
                direction = Direction.IN,
                occurredAtEpochMs = 1_700_000_000_000L,
                note = "existing",
            ),
        )
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.OUT, "new")

        assertEquals(ConfirmResult.AlreadyConfirmed, result)
        assertEquals(1, store.ledger.size)
        assertEquals(50L, store.ledger.single().id)
        assertEquals(Direction.IN, store.ledger.single().direction)
        assertEquals("existing", store.ledger.single().note)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertNull(store.drafts.getValue(1L).note)
    }

    @Test
    fun rollbackWhenDraftUpdateAffectsZeroRows() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        store.markConfirmedRows = 0
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "Luong")

        assertEquals(ConfirmResult.Failed, result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertEquals(Direction.OUT, store.drafts.getValue(1L).direction)
        assertNull(store.drafts.getValue(1L).note)
    }

    @Test
    fun failedLedgerInsertRollsBackAndReturnsFailed() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        store.failInsert = true
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, "Luong")

        assertEquals(ConfirmResult.Failed, result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertNull(store.drafts.getValue(1L).note)
    }

    @Test
    fun ledgerLookupFailureDuringConflictResolutionReturnsFailed() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        store.failInsert = true
        store.ledgerExistsThrows = true
        val repository = LedgerRepository(store)

        val result = repository.confirmDraft(1L, Direction.IN, null)

        assertEquals(ConfirmResult.Failed, result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
    }

    @Test
    fun skipDraftMarksSkippedWithoutCreatingLedgerEntry() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.skipDraft(1L)

        assertEquals(SkipResult.Skipped, result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertEquals(1, store.transactionCount)
    }

    @Test
    fun skipAlreadySkippedIsIdempotent() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(status = DraftStatus.SKIPPED))
        val repository = LedgerRepository(store)

        val result = repository.skipDraft(1L)

        assertEquals(SkipResult.AlreadySkipped, result)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
    }

    @Test
    fun skipConfirmedDraftIsRejectedAndKeepsLedger() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord(status = DraftStatus.CONFIRMED))
        store.ledger.add(
            StoredLedgerRow(
                id = 7L,
                draftId = 1L,
                source = TransactionSource.VCB,
                amountVnd = 120_000L,
                direction = Direction.OUT,
                occurredAtEpochMs = 1_700_000_000_000L,
                note = null,
            ),
        )
        val repository = LedgerRepository(store)

        val result = repository.skipDraft(1L)

        assertEquals(SkipResult.Rejected(SkipRejection.CONFIRMED), result)
        assertEquals(1, store.ledger.size)
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)
    }

    @Test
    fun skipMissingDraftIsRejected() = runBlocking {
        val store = newStore()
        val repository = LedgerRepository(store)

        val result = repository.skipDraft(42L)

        assertEquals(SkipResult.Rejected(SkipRejection.NOT_FOUND), result)
    }

    @Test
    fun skipRollbackWhenUpdateAffectsZeroRows() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        store.markSkippedRows = 0
        val repository = LedgerRepository(store)

        val result = repository.skipDraft(1L)

        assertEquals(SkipResult.Failed, result)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
    }

    @Test
    fun setOpeningBalanceUpdatesOnlyAccount() = runBlocking {
        val store = newStore()
        store.putDraft(draftRecord())
        val repository = LedgerRepository(store)

        val result = repository.setOpeningBalance(TransactionSource.BIDV, 2_500_000L)

        assertEquals(OpeningBalanceSaveResult.Saved, result)
        assertEquals(2_500_000L, store.accounts.getValue(TransactionSource.BIDV).openingBalanceVnd)
        assertEquals(0L, store.accounts.getValue(TransactionSource.VCB).openingBalanceVnd)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertTrue(store.ledger.isEmpty())
    }

    @Test
    fun setOpeningBalanceRejectsNegativeWithoutWrite() = runBlocking {
        val store = newStore()
        val repository = LedgerRepository(store)

        val result = repository.setOpeningBalance(TransactionSource.VCB, -1L)

        assertEquals(OpeningBalanceSaveResult.Invalid, result)
        assertEquals(0L, store.accounts.getValue(TransactionSource.VCB).openingBalanceVnd)
    }

    @Test
    fun setOpeningBalanceReturnsFailedWhenAccountMissingOrUpdateFails() = runBlocking {
        val store = FakeLedgerStore()
        val repository = LedgerRepository(store)
        assertEquals(
            OpeningBalanceSaveResult.Failed,
            repository.setOpeningBalance(TransactionSource.VCB, 100L),
        )

        val store2 = newStore()
        store2.updateOpeningRows = 0
        val repository2 = LedgerRepository(store2)
        assertEquals(
            OpeningBalanceSaveResult.Failed,
            repository2.setOpeningBalance(TransactionSource.VCB, 100L),
        )
    }
}
