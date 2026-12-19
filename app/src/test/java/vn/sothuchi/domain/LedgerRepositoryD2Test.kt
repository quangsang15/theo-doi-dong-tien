package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.ui.DraftCardState

class LedgerRepositoryD2Test {

    private class FakeLedgerStore : LedgerStore {
        val drafts = LinkedHashMap<Long, DraftRecord>()
        val accounts = LinkedHashMap<TransactionSource, Account>()
        val ledger = LinkedHashMap<Long, LedgerStoredEntry>()
        var nextLedgerId = 1L
        var transactionCount = 0

        var failUpdateLedgerRows: Int? = null
        var failDeleteLedgerRows: Int? = null
        var failUpdateDraftRows: Int? = null
        var failDeleteDraftRows: Int? = null
        var failMarkSkippedFromConfirmedRows: Int? = null
        var failMarkConfirmedFromSkippedRows: Int? = null
        var failRestoreSkippedRows: Int? = null
        var failInsertLedgerExact: Boolean = false
        var failInsertDraftExact: Boolean = false

        fun seedAccounts(vcbOpening: Long = 0L) {
            TransactionSource.entries.forEach { source ->
                accounts[source] = Account(source, if (source == TransactionSource.VCB) vcbOpening else 0L)
            }
        }

        fun putDraft(record: DraftRecord) {
            drafts[record.id] = record
        }

        fun putLedger(entry: LedgerStoredEntry) {
            ledger[entry.id] = entry
            if (entry.id >= nextLedgerId) nextLedgerId = entry.id + 1
        }

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            transactionCount++
            val draftsBackup = LinkedHashMap(drafts)
            val accountsBackup = LinkedHashMap(accounts)
            val ledgerBackup = LinkedHashMap(ledger)
            val nextIdBackup = nextLedgerId
            return try {
                block()
            } catch (error: Exception) {
                drafts.clear(); drafts.putAll(draftsBackup)
                accounts.clear(); accounts.putAll(accountsBackup)
                ledger.clear(); ledger.putAll(ledgerBackup)
                nextLedgerId = nextIdBackup
                throw error
            }
        }

        override suspend fun findDraft(draftId: Long): DraftRecord? = drafts[draftId]

        override suspend fun findAccount(source: TransactionSource): Account? = accounts[source]

        override suspend fun ledgerExistsForDraft(draftId: Long): Boolean =
            ledger.values.any { it.draftId == draftId }

        override suspend fun insertLedger(
            draftId: Long,
            source: TransactionSource,
            amountVnd: Long,
            direction: Direction,
            occurredAtEpochMs: Long,
            note: String?,
        ): Long {
            if (ledger.values.any { it.draftId == draftId }) throw IllegalStateException("synthetic conflict")
            val id = nextLedgerId++
            ledger[id] = LedgerStoredEntry(
                id = id,
                source = source,
                amountVnd = amountVnd,
                direction = direction,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                category = null,
                draftId = draftId,
            )
            return id
        }

        override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int {
            val current = drafts[draftId] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[draftId] = current.copy(direction = direction, note = note, status = DraftStatus.CONFIRMED)
            return 1
        }

        override suspend fun markDraftSkipped(draftId: Long): Int {
            val current = drafts[draftId] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[draftId] = current.copy(status = DraftStatus.SKIPPED)
            return 1
        }

        override suspend fun updateOpeningBalance(source: TransactionSource, openingBalanceVnd: Long): Int {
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
            val id = nextLedgerId++
            ledger[id] = LedgerStoredEntry(
                id = id,
                source = source,
                amountVnd = amountVnd,
                direction = direction,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                category = category,
                draftId = null,
            )
            return id
        }

        override suspend fun findLedgerById(id: Long): LedgerStoredEntry? = ledger[id]

        override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long {
            if (failInsertLedgerExact) throw IllegalStateException("synthetic insert failure")
            if (entry.id <= 0L) throw IllegalStateException("synthetic invalid id")
            if (ledger.containsKey(entry.id)) throw IllegalStateException("synthetic duplicate id")
            if (entry.draftId != null && ledger.values.any { it.draftId == entry.draftId }) {
                throw IllegalStateException("synthetic duplicate draftId")
            }
            ledger[entry.id] = entry
            if (entry.id >= nextLedgerId) nextLedgerId = entry.id + 1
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
            failUpdateLedgerRows?.let { return it }
            val current = ledger[id] ?: return 0
            if (findAccount(source) == null) return 0
            ledger[id] = current.copy(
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
            failDeleteLedgerRows?.let { return it }
            return if (ledger.remove(id) != null) 1 else 0
        }

        override suspend fun updateDraftFields(
            id: Long,
            amountVnd: Long,
            direction: Direction,
            note: String?,
        ): Int {
            failUpdateDraftRows?.let { return it }
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts[id] = current.copy(amountVnd = amountVnd, direction = direction, note = note)
            return 1
        }

        override suspend fun deleteDraftById(id: Long): Int {
            failDeleteDraftRows?.let { return it }
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.DRAFT) return 0
            drafts.remove(id)
            return 1
        }

        override suspend fun insertDraftExact(record: DraftRecord): Long {
            if (failInsertDraftExact) throw IllegalStateException("synthetic insert failure")
            if (record.id <= 0L) throw IllegalStateException("synthetic invalid id")
            if (drafts.containsKey(record.id) || drafts.values.any { it.dedupeKey == record.dedupeKey }) {
                throw IllegalStateException("synthetic duplicate")
            }
            drafts[record.id] = record
            return record.id
        }

        override suspend fun restoreSkippedToDraft(id: Long): Int {
            failRestoreSkippedRows?.let { return it }
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.SKIPPED) return 0
            drafts[id] = current.copy(status = DraftStatus.DRAFT)
            return 1
        }

        override suspend fun markSkippedFromConfirmed(id: Long): Int {
            failMarkSkippedFromConfirmedRows?.let { return it }
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.CONFIRMED) return 0
            drafts[id] = current.copy(status = DraftStatus.SKIPPED)
            return 1
        }

        override suspend fun markConfirmedFromSkipped(id: Long): Int {
            failMarkConfirmedFromSkippedRows?.let { return it }
            val current = drafts[id] ?: return 0
            if (current.status != DraftStatus.SKIPPED) return 0
            drafts[id] = current.copy(status = DraftStatus.CONFIRMED)
            return 1
        }
    }

    private fun syntheticKey(id: Long): String = id.toString(16).padStart(64, '0')

    private fun draft(
        id: Long = 1L,
        source: TransactionSource = TransactionSource.VCB,
        amountVnd: Long = 120_000L,
        direction: Direction = Direction.OUT,
        occurredAtEpochMs: Long = 1_700_000_000_000L,
        balanceVnd: Long? = 1_000_000L,
        note: String? = null,
        status: DraftStatus = DraftStatus.CONFIRMED,
    ) = DraftRecord(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = syntheticKey(id),
        note = note,
        status = status,
    )

    private fun ledgerEntry(
        id: Long = 10L,
        source: TransactionSource = TransactionSource.VCB,
        amountVnd: Long = 120_000L,
        direction: Direction = Direction.OUT,
        occurredAtEpochMs: Long = 1_700_000_000_000L,
        note: String? = null,
        category: BasicCategory? = null,
        draftId: Long? = 1L,
    ) = LedgerStoredEntry(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
        category = category,
        draftId = draftId,
    )

    private fun FakeLedgerStore.derivedFor(source: TransactionSource): Long =
        BalanceCalculator.deriveBalance(
            accounts.values.first { it.source == source }.openingBalanceVnd,
            ledger.values
                .filter { it.source == source }
                .map { LedgerEntry(it.id, it.source, it.amountVnd, it.direction, it.occurredAtEpochMs, it.note, it.category) },
        )

    private fun newStore(vcbOpening: Long = 0L): FakeLedgerStore =
        FakeLedgerStore().apply { seedAccounts(vcbOpening) }

    @Test
    fun addManualEntryInsertsLedgerWithNullDraftAndCategoryWithoutTouchingDrafts() = runBlocking {
        val store = newStore(vcbOpening = 1_000_000L)
        val existingDraft = draft(status = DraftStatus.DRAFT, note = null)
        store.putDraft(existingDraft)
        val repository = LedgerRepository(store)

        val result = repository.addManualEntry(
            source = TransactionSource.VCB,
            direction = Direction.OUT,
            category = BasicCategory.FOOD,
            amountVnd = 45_000L,
            rawNote = "  Ăn   trưa\nSYNTHETIC ",
            occurredAtEpochMs = 1_700_000_000_500L,
        )

        assertTrue(result is AddEntryResult.Added)
        val row = store.ledger.values.single()
        assertEquals((result as AddEntryResult.Added).ledgerId, row.id)
        assertEquals(TransactionSource.VCB, row.source)
        assertEquals(45_000L, row.amountVnd)
        assertEquals(Direction.OUT, row.direction)
        assertEquals(1_700_000_000_500L, row.occurredAtEpochMs)
        assertEquals("Ăn trưa SYNTHETIC", row.note)
        assertEquals(BasicCategory.FOOD, row.category)
        assertNull(row.draftId)
        assertEquals(mapOf(1L to existingDraft), store.drafts.toMap())
        assertEquals(955_000L, store.derivedFor(TransactionSource.VCB))
        assertEquals(1, store.transactionCount)
    }

    @Test
    fun addManualEntryWorksForAnyFixedAccountAndLargeAmounts() = runBlocking {
        val store = newStore()
        val repository = LedgerRepository(store)

        repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.SALARY, 2_500_000_000L, null, 10L)
        repository.addManualEntry(TransactionSource.ZALOPAY, Direction.OUT, BasicCategory.OTHER, 15_000L, null, 20L)

        assertEquals(2_500_000_000L, store.derivedFor(TransactionSource.VCB))
        assertEquals(-15_000L, store.derivedFor(TransactionSource.ZALOPAY))
        assertEquals(0L, store.derivedFor(TransactionSource.BIDV))
        assertEquals(2, store.ledger.size)
        assertTrue(store.ledger.values.all { it.draftId == null })
    }

    @Test
    fun addManualEntryRejectsInvalidInputsWithoutWrites() = runBlocking {
        val store = newStore()
        val repository = LedgerRepository(store)

        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT),
            repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, 0L, null, 1L),
        )
        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT),
            repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, -1L, null, 1L),
        )
        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.INVALID_TIME),
            repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, 10L, null, -1L),
        )
        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.INVALID_NOTE),
            repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, 10L, "a".repeat(121), 1L),
        )
        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.INVALID_NOTE),
            repository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, 10L, "bad\u0000", 1L),
        )
        assertTrue(store.ledger.isEmpty())
        assertEquals(0, store.transactionCount)

        val noAccountStore = FakeLedgerStore()
        val noAccountRepository = LedgerRepository(noAccountStore)
        assertEquals(
            AddEntryResult.Rejected(LedgerMutationRejection.MISSING_ACCOUNT),
            noAccountRepository.addManualEntry(TransactionSource.VCB, Direction.IN, BasicCategory.OTHER, 10L, null, 1L),
        )
        assertTrue(noAccountStore.ledger.isEmpty())
    }

    @Test
    fun editLedgerEntryUpdatesAllEditableFieldsWithoutTouchingLinkedDraftOrObservation() = runBlocking {
        val store = newStore(vcbOpening = 500_000L)
        val linkedDraft = draft(id = 1L, status = DraftStatus.CONFIRMED, note = "captured note", balanceVnd = 777_000L)
        store.putDraft(linkedDraft)
        val original = ledgerEntry(id = 10L, category = BasicCategory.FOOD, note = "old", draftId = 1L)
        store.putLedger(original)
        val repository = LedgerRepository(store)

        val result = repository.editLedgerEntry(
            id = 10L,
            source = TransactionSource.BIDV,
            direction = Direction.IN,
            category = BasicCategory.SALARY,
            amountVnd = 999_000L,
            rawNote = "  new   note  ",
            occurredAtEpochMs = 9_999L,
        )

        assertEquals(EditLedgerResult.Edited(original), result)
        val updated = store.ledger.getValue(10L)
        assertEquals(10L, updated.id)
        assertEquals(TransactionSource.BIDV, updated.source)
        assertEquals(Direction.IN, updated.direction)
        assertEquals(BasicCategory.SALARY, updated.category)
        assertEquals(999_000L, updated.amountVnd)
        assertEquals("new note", updated.note)
        assertEquals(9_999L, updated.occurredAtEpochMs)
        assertEquals(1L, updated.draftId)
        assertEquals(1, store.ledger.size)
        assertEquals(linkedDraft, store.drafts.getValue(1L))
        assertEquals(999_000L, store.derivedFor(TransactionSource.BIDV))
        assertEquals(500_000L, store.derivedFor(TransactionSource.VCB))
    }

    @Test
    fun editLedgerEntryPreservesNullCategoryForLegacyRowsAndRejectsInvalidInput() = runBlocking {
        val store = newStore()
        val original = ledgerEntry(id = 10L, category = null, draftId = null)
        store.putLedger(original)
        val repository = LedgerRepository(store)

        val keptNull = repository.editLedgerEntry(
            10L, TransactionSource.VCB, Direction.IN, null, 5_000L, null, 2_000L,
        )
        assertTrue(keptNull is EditLedgerResult.Edited)
        assertNull(store.ledger.getValue(10L).category)

        assertEquals(
            EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT),
            repository.editLedgerEntry(10L, TransactionSource.VCB, Direction.IN, null, 0L, null, 2_000L),
        )
        assertEquals(
            EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_NOTE),
            repository.editLedgerEntry(10L, TransactionSource.VCB, Direction.IN, null, 5_000L, "a".repeat(121), 2_000L),
        )
        assertEquals(
            EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_TIME),
            repository.editLedgerEntry(10L, TransactionSource.VCB, Direction.IN, null, 5_000L, null, -5L),
        )
        assertEquals(
            EditLedgerResult.Rejected(LedgerMutationRejection.NOT_FOUND),
            repository.editLedgerEntry(99L, TransactionSource.VCB, Direction.IN, null, 5_000L, null, 2_000L),
        )
        store.accounts.remove(TransactionSource.BIDV)
        assertEquals(
            EditLedgerResult.Rejected(LedgerMutationRejection.MISSING_ACCOUNT),
            repository.editLedgerEntry(10L, TransactionSource.BIDV, Direction.IN, null, 5_000L, null, 2_000L),
        )
        assertEquals(5_000L, store.ledger.getValue(10L).amountVnd)
    }

    @Test
    fun editLedgerEntryRollsBackWhenConditionalUpdateReturnsZeroRows() = runBlocking {
        val store = newStore()
        val original = ledgerEntry(id = 10L, amountVnd = 100L, draftId = null)
        store.putLedger(original)
        store.failUpdateLedgerRows = 0
        val repository = LedgerRepository(store)

        val result = repository.editLedgerEntry(
            10L, TransactionSource.BIDV, Direction.IN, BasicCategory.OTHER, 500L, "x", 999L,
        )

        assertEquals(EditLedgerResult.Failed, result)
        assertEquals(original, store.ledger.getValue(10L))
    }

    @Test
    fun deleteManualLedgerRemovesOnlyThatRowAndRejectsMissing() = runBlocking {
        val store = newStore(vcbOpening = 100_000L)
        val first = ledgerEntry(id = 10L, amountVnd = 30_000L, direction = Direction.OUT, draftId = null)
        val second = ledgerEntry(id = 11L, amountVnd = 20_000L, direction = Direction.IN, draftId = null)
        store.putLedger(first)
        store.putLedger(second)
        val repository = LedgerRepository(store)

        val result = repository.deleteLedgerEntry(10L)

        assertEquals(DeleteLedgerResult.Deleted(first), result)
        assertEquals(mapOf(11L to second), store.ledger.toMap())
        assertEquals(120_000L, store.derivedFor(TransactionSource.VCB))
        assertEquals(
            DeleteLedgerResult.Rejected(LedgerMutationRejection.NOT_FOUND),
            repository.deleteLedgerEntry(10L),
        )
        assertEquals(2, store.transactionCount)
    }

    @Test
    fun deleteLinkedLedgerAtomicallySkipsDraftAndUndoRestoresBoth() = runBlocking {
        val store = newStore(vcbOpening = 100_000L)
        val linkedDraft = draft(id = 1L, status = DraftStatus.CONFIRMED, balanceVnd = 777_000L)
        store.putDraft(linkedDraft)
        val original = ledgerEntry(id = 10L, amountVnd = 30_000L, draftId = 1L, category = BasicCategory.BILL)
        store.putLedger(original)
        val repository = LedgerRepository(store)

        val deleted = repository.deleteLedgerEntry(10L)

        assertEquals(DeleteLedgerResult.Deleted(original), deleted)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertEquals(777_000L, store.drafts.getValue(1L).balanceVnd)
        assertEquals(100_000L, store.derivedFor(TransactionSource.VCB))
        val reported = ReportedBalanceSelector.latestFor(store.drafts.values.toList(), TransactionSource.VCB)
        assertNotNull(reported)
        assertEquals(777_000L, reported!!.balanceVnd)

        val undo = repository.undoDeleteLedger(original)

        assertEquals(UndoResult.Restored, undo)
        assertEquals(original, store.ledger.getValue(10L))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)
        assertEquals(linkedDraft.copy(status = DraftStatus.CONFIRMED), store.drafts.getValue(1L))
        assertEquals(70_000L, store.derivedFor(TransactionSource.VCB))
    }

    @Test
    fun deleteLinkedLedgerFailsClosedAndRollsBackWhenDraftMissingOrNotConfirmedOrRowFails() = runBlocking {
        val store = newStore()
        val orphanLedger = ledgerEntry(id = 10L, draftId = 99L)
        store.putLedger(orphanLedger)
        val repository = LedgerRepository(store)

        assertEquals(DeleteLedgerResult.Failed, repository.deleteLedgerEntry(10L))
        assertEquals(mapOf(10L to orphanLedger), store.ledger.toMap())

        val store2 = newStore()
        val draftInDraftState = draft(id = 1L, status = DraftStatus.DRAFT)
        store2.putDraft(draftInDraftState)
        val ledger2 = ledgerEntry(id = 10L, draftId = 1L)
        store2.putLedger(ledger2)
        assertEquals(DeleteLedgerResult.Failed, LedgerRepository(store2).deleteLedgerEntry(10L))
        assertEquals(mapOf(10L to ledger2), store2.ledger.toMap())
        assertEquals(draftInDraftState, store2.drafts.getValue(1L))

        val store3 = newStore()
        store3.putDraft(draft(id = 1L, status = DraftStatus.CONFIRMED))
        store3.putLedger(ledgerEntry(id = 10L, draftId = 1L))
        store3.failDeleteLedgerRows = 0
        assertEquals(DeleteLedgerResult.Failed, LedgerRepository(store3).deleteLedgerEntry(10L))
        assertEquals(1, store3.ledger.size)
        assertEquals(DraftStatus.CONFIRMED, store3.drafts.getValue(1L).status)

        val store4 = newStore()
        store4.putDraft(draft(id = 1L, status = DraftStatus.CONFIRMED))
        store4.putLedger(ledgerEntry(id = 10L, draftId = 1L))
        store4.failMarkSkippedFromConfirmedRows = 0
        assertEquals(DeleteLedgerResult.Failed, LedgerRepository(store4).deleteLedgerEntry(10L))
        assertEquals(1, store4.ledger.size)
        assertEquals(DraftStatus.CONFIRMED, store4.drafts.getValue(1L).status)
    }

    @Test
    fun undoDeleteLedgerFailsCleanlyOnConflictsWithNoPartialState() = runBlocking {
        val store = newStore()
        store.putDraft(draft(id = 1L, status = DraftStatus.CONFIRMED))
        val original = ledgerEntry(id = 10L, draftId = 1L)
        store.putLedger(original)
        val originalDraft = store.drafts.getValue(1L)
        val repository = LedgerRepository(store)
        repository.deleteLedgerEntry(10L)
        val replacement = ledgerEntry(id = 10L, amountVnd = 1L, draftId = null)
        store.putLedger(replacement)

        assertEquals(UndoResult.Failed, repository.undoDeleteLedger(original))
        assertEquals(mapOf(10L to replacement), store.ledger.toMap())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)

        // draft status changed so restoring CONFIRMED conflicts -> rollback inserted ledger
        store.ledger.clear()
        store.drafts[1L] = originalDraft.copy(status = DraftStatus.DRAFT)
        assertEquals(UndoResult.Failed, repository.undoDeleteLedger(original))
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)

        // insert failure rolls back
        store.drafts[1L] = originalDraft.copy(status = DraftStatus.SKIPPED)
        store.failInsertLedgerExact = true
        assertEquals(UndoResult.Failed, repository.undoDeleteLedger(original))
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
    }

    @Test
    fun undoEditLedgerRestoresPreviousValuesAndFailsWhenRowMissing() = runBlocking {
        val store = newStore()
        val original = ledgerEntry(id = 10L, category = BasicCategory.FOOD, draftId = null)
        store.putLedger(original)
        val repository = LedgerRepository(store)

        val edited = repository.editLedgerEntry(
            10L, TransactionSource.BIDV, Direction.IN, BasicCategory.SALARY, 999L, "changed", 42L,
        ) as EditLedgerResult.Edited
        assertEquals(UndoResult.Restored, repository.undoEditLedger(edited.previous))
        assertEquals(original, store.ledger.getValue(10L))

        store.ledger.clear()
        assertEquals(UndoResult.Failed, repository.undoEditLedger(original))
    }

    @Test
    fun editDraftOnlyDraftUpdatesAmountDirectionAndNote() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT, note = "old", balanceVnd = 555_000L)
        store.putDraft(original)
        val repository = LedgerRepository(store)

        val result = repository.editDraft(1L, 75_000L, Direction.IN, "  new   note  ")

        assertEquals(EditDraftResult.Edited(original), result)
        val updated = store.drafts.getValue(1L)
        assertEquals(75_000L, updated.amountVnd)
        assertEquals(Direction.IN, updated.direction)
        assertEquals("new note", updated.note)
        assertEquals(original.copy(amountVnd = 75_000L, direction = Direction.IN, note = "new note"), updated)

        assertEquals(
            EditDraftResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT),
            repository.editDraft(1L, 0L, Direction.IN, null),
        )
        assertEquals(
            EditDraftResult.Rejected(LedgerMutationRejection.INVALID_NOTE),
            repository.editDraft(1L, 1_000L, Direction.IN, "a".repeat(121)),
        )
        assertEquals(
            EditDraftResult.Rejected(LedgerMutationRejection.NOT_FOUND),
            repository.editDraft(99L, 1_000L, Direction.IN, null),
        )
        for (status in listOf(DraftStatus.CONFIRMED, DraftStatus.SKIPPED)) {
            val other = draft(id = 2L, status = status)
            store.putDraft(other)
            assertEquals(
                EditDraftResult.Rejected(LedgerMutationRejection.INVALID_STATE),
                repository.editDraft(2L, 1_000L, Direction.IN, null),
            )
            assertEquals(other, store.drafts.getValue(2L))
        }
    }

    @Test
    fun editedDraftDirectionAndNoteFlowIntoConfirmInsteadOfStaleCardValues() = runBlocking {
        val store = newStore()
        val original = draft(
            id = 1L,
            status = DraftStatus.DRAFT,
            direction = Direction.OUT,
            note = null,
            amountVnd = 120_000L,
        )
        store.putDraft(original)
        val repository = LedgerRepository(store)

        // Card starts from the stored draft values.
        val initialCard = DraftCardState.forDraft(original)
        assertEquals(Direction.OUT, initialCard.direction)
        assertEquals("", initialCard.noteText)

        // Edit draft persists a new direction/note; the inbox re-emits the updated draft for the same id.
        assertEquals(
            EditDraftResult.Edited(original),
            repository.editDraft(1L, 120_000L, Direction.IN, "edited note"),
        )
        val editedDraft = store.drafts.getValue(1L)
        assertEquals(Direction.IN, editedDraft.direction)
        assertEquals("edited note", editedDraft.note)

        // Card working state follows the edited draft and confirm passes those values, not stale ones.
        val syncedCard = initialCard.syncFrom(editedDraft)
        val confirmValues = requireNotNull(syncedCard.confirmValues())
        assertEquals(Direction.IN, confirmValues.direction)
        assertEquals("edited note", confirmValues.note)

        val result = repository.confirmDraft(1L, confirmValues.direction, confirmValues.note)

        assertTrue(result is ConfirmResult.Posted)
        val ledgerRow = store.ledger.values.single()
        assertEquals(Direction.IN, ledgerRow.direction)
        assertEquals("edited note", ledgerRow.note)
        assertEquals(120_000L, ledgerRow.amountVnd)
        val confirmedDraft = store.drafts.getValue(1L)
        assertEquals(DraftStatus.CONFIRMED, confirmedDraft.status)
        assertEquals(Direction.IN, confirmedDraft.direction)
        assertEquals("edited note", confirmedDraft.note)
    }

    @Test
    fun editDraftRollsBackWhenUpdateAffectsZeroRows() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT)
        store.putDraft(original)
        store.failUpdateDraftRows = 0
        val repository = LedgerRepository(store)

        val result = repository.editDraft(1L, 50_000L, Direction.IN, "x")

        assertEquals(EditDraftResult.Failed, result)
        assertEquals(original, store.drafts.getValue(1L))
    }

    @Test
    fun undoEditDraftRestoresPreviousOrFailsWhenDraftLeftDraftState() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT, note = "old", amountVnd = 120_000L)
        store.putDraft(original)
        val repository = LedgerRepository(store)

        val edited = repository.editDraft(1L, 55_000L, Direction.IN, "changed") as EditDraftResult.Edited
        assertEquals(UndoResult.Restored, repository.undoEditDraft(edited.previous))
        assertEquals(original, store.drafts.getValue(1L))

        val editedAgain = repository.editDraft(1L, 66_000L, Direction.OUT, "again") as EditDraftResult.Edited
        store.drafts[1L] = store.drafts.getValue(1L).copy(status = DraftStatus.SKIPPED)
        assertEquals(UndoResult.Failed, repository.undoEditDraft(editedAgain.previous))
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertEquals(66_000L, store.drafts.getValue(1L).amountVnd)
    }

    @Test
    fun deleteDraftOnlyDraftAndUndoRestoresExactSnapshotIncludingDedupeKey() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT, note = "syn")
        store.putDraft(original)
        val repository = LedgerRepository(store)

        val deleted = repository.deleteDraft(1L)

        assertEquals(DeleteDraftResult.Deleted(original), deleted)
        assertTrue(store.drafts.isEmpty())

        assertEquals(UndoResult.Restored, repository.undoDeleteDraft(original))
        assertEquals(original, store.drafts.getValue(1L))

        store.drafts[1L] = original.copy(status = DraftStatus.CONFIRMED)
        assertEquals(
            DeleteDraftResult.Rejected(LedgerMutationRejection.INVALID_STATE),
            repository.deleteDraft(1L),
        )
        assertEquals(
            DeleteDraftResult.Rejected(LedgerMutationRejection.NOT_FOUND),
            repository.deleteDraft(99L),
        )
    }

    @Test
    fun undoDeleteDraftFailsCleanlyWhenIdOrDedupeKeyIsTaken() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT)
        store.putDraft(original)
        val repository = LedgerRepository(store)
        repository.deleteDraft(1L)

        val reposted = draft(id = 2L, status = DraftStatus.DRAFT).copy(dedupeKey = original.dedupeKey)
        store.putDraft(reposted)
        assertEquals(UndoResult.Failed, repository.undoDeleteDraft(original))
        assertEquals(mapOf(2L to reposted), store.drafts.toMap())

        store.drafts.clear()
        val idTaken = draft(id = 1L, status = DraftStatus.DRAFT).copy(dedupeKey = syntheticKey(99L))
        store.putDraft(idTaken)
        assertEquals(UndoResult.Failed, repository.undoDeleteDraft(original))
        assertEquals(mapOf(1L to idTaken), store.drafts.toMap())
    }

    @Test
    fun deleteDraftRollsBackWhenConditionalDeleteAffectsZeroRows() = runBlocking {
        val store = newStore()
        val original = draft(id = 1L, status = DraftStatus.DRAFT)
        store.putDraft(original)
        store.failDeleteDraftRows = 0
        val repository = LedgerRepository(store)

        assertEquals(DeleteDraftResult.Failed, repository.deleteDraft(1L))
        assertEquals(original, store.drafts.getValue(1L))
    }

    @Test
    fun restoreSkippedDraftMovesOnlySkippedToDraftWithoutLedgerOrBalanceEffect() = runBlocking {
        val store = newStore(vcbOpening = 100_000L)
        val skipped = draft(id = 1L, status = DraftStatus.SKIPPED, balanceVnd = 500_000L)
        store.putDraft(skipped)
        val repository = LedgerRepository(store)

        assertEquals(RestoreSkippedResult.Restored, repository.restoreSkippedDraft(1L))
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertTrue(store.ledger.isEmpty())
        assertEquals(100_000L, store.derivedFor(TransactionSource.VCB))
        assertEquals(
            500_000L,
            ReportedBalanceSelector.latestFor(store.drafts.values.toList(), TransactionSource.VCB)!!.balanceVnd,
        )

        assertEquals(
            RestoreSkippedResult.Rejected(LedgerMutationRejection.INVALID_STATE),
            repository.restoreSkippedDraft(1L),
        )
        store.putDraft(draft(id = 2L, status = DraftStatus.CONFIRMED))
        assertEquals(
            RestoreSkippedResult.Rejected(LedgerMutationRejection.INVALID_STATE),
            repository.restoreSkippedDraft(2L),
        )
        assertEquals(
            RestoreSkippedResult.Rejected(LedgerMutationRejection.NOT_FOUND),
            repository.restoreSkippedDraft(99L),
        )
    }

    @Test
    fun restoreSkippedDraftFailsClosedWhenLedgerAlreadyExistsOrUpdateFails() = runBlocking {
        val store = newStore()
        store.putDraft(draft(id = 1L, status = DraftStatus.SKIPPED))
        store.putLedger(ledgerEntry(id = 10L, draftId = 1L))
        val repository = LedgerRepository(store)

        assertEquals(RestoreSkippedResult.Failed, repository.restoreSkippedDraft(1L))
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertEquals(1, store.ledger.size)

        val store2 = newStore()
        store2.putDraft(draft(id = 1L, status = DraftStatus.SKIPPED))
        store2.failRestoreSkippedRows = 0
        assertEquals(RestoreSkippedResult.Failed, LedgerRepository(store2).restoreSkippedDraft(1L))
        assertEquals(DraftStatus.SKIPPED, store2.drafts.getValue(1L).status)
    }

    @Test
    fun balancesAreAlwaysDerivedFromOpeningAndConfirmedLedgerRowsAcrossOperations() = runBlocking {
        val store = newStore(vcbOpening = 1_000_000L)
        store.putDraft(draft(id = 1L, source = TransactionSource.VCB, status = DraftStatus.DRAFT, amountVnd = 999_999L))
        store.putDraft(draft(id = 2L, source = TransactionSource.VCB, status = DraftStatus.SKIPPED, amountVnd = 888_888L, balanceVnd = 400_000L))
        val repository = LedgerRepository(store)

        assertEquals(1_000_000L, store.derivedFor(TransactionSource.VCB))

        val added = repository.addManualEntry(TransactionSource.VCB, Direction.OUT, BasicCategory.FOOD, 50_000L, null, 10L) as AddEntryResult.Added
        assertEquals(950_000L, store.derivedFor(TransactionSource.VCB))

        repository.editLedgerEntry(added.ledgerId, TransactionSource.VCB, Direction.OUT, BasicCategory.FOOD, 60_000L, null, 10L)
        assertEquals(940_000L, store.derivedFor(TransactionSource.VCB))

        repository.deleteLedgerEntry(added.ledgerId)
        assertEquals(1_000_000L, store.derivedFor(TransactionSource.VCB))

        val summaries = BalanceCalculator.summarize(
            accounts = store.accounts.values.toList(),
            entries = store.ledger.values.map { LedgerEntry(it.id, it.source, it.amountVnd, it.direction, it.occurredAtEpochMs, it.note, it.category) },
            reportedDrafts = store.drafts.values.toList(),
        )
        val vcb = summaries.first { it.account.source == TransactionSource.VCB }
        assertEquals(1_000_000L, vcb.derivedVnd)
        assertEquals(400_000L, vcb.reportedVnd)
        assertFalse(vcb.derivedVnd == vcb.reportedVnd)
    }
}
