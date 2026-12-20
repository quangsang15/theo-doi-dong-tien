package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtDraftConfirmRepositoryTest {

    private fun store(): FakeDebtTransferStore =
        FakeDebtTransferStore().apply {
            seedAccounts()
            accounts[TransactionSource.VCB] = Account(TransactionSource.VCB, 1_000_000L)
        }

    private fun draft(
        id: Long = 1L,
        source: TransactionSource = TransactionSource.VCB,
        amountVnd: Long = 200_000L,
        direction: Direction = Direction.OUT,
        occurredAt: Long = 1_700_000_000_000L,
        note: String? = null,
        status: DraftStatus = DraftStatus.DRAFT,
        dedupeChar: Char = 'a',
    ) = DraftRecord(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAt,
        balanceVnd = null,
        dedupeKey = dedupeChar.toString().repeat(64),
        note = note,
        status = status,
    )

    private fun storedRow(
        id: Long,
        kind: LedgerKind,
        direction: Direction,
        amount: Long,
        personId: Long? = null,
        transferId: Long? = null,
        draftId: Long? = null,
        source: TransactionSource = TransactionSource.VCB,
        category: BasicCategory? = null,
        occurredAt: Long = 1_000L,
        note: String? = null,
    ) = LedgerStoredEntry(
        id = id,
        source = source,
        amountVnd = amount,
        direction = direction,
        occurredAtEpochMs = occurredAt,
        note = note,
        category = category,
        draftId = draftId,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    private fun receivable(store: FakeDebtTransferStore, personId: Long): Long =
        DebtCalculator.receivable(personId, store.ledger.values.map { it.toLedgerEntry() })

    private fun payable(store: FakeDebtTransferStore, personId: Long): Long =
        DebtCalculator.payable(personId, store.ledger.values.map { it.toLedgerEntry() })

    private fun LedgerStoredEntry.toLedgerEntry() = LedgerEntry(
        id, source, amountVnd, direction, occurredAtEpochMs, note, category, kind, personId, transferId,
    )

    @Test
    fun confirmEachDebtKindPostsExactRowAndMarksDraftConfirmed() = runBlocking {
        val kinds = listOf(
            LedgerKind.DEBT_LENDING,
            LedgerKind.DEBT_BORROWING,
            LedgerKind.DEBT_COLLECT,
            LedgerKind.DEBT_REPAY,
        )
        kinds.forEachIndexed { index, kind ->
            val store = store()
            val repository = DebtTransferRepository(store)
            val draftId = 10L + index
            val draft = draft(
                id = draftId,
                source = TransactionSource.BIDV,
                amountVnd = 123_000L,
                direction = if (index % 2 == 0) Direction.IN else Direction.OUT,
                occurredAt = 9_000L + index,
                note = "original",
                dedupeChar = ('a' + index),
            )
            store.putDraft(draft)
            val existingPersonId: Long?
            if (kind == LedgerKind.DEBT_COLLECT) {
                store.putPerson(1L, "Nguyễn Văn A")
                store.putLedger(storedRow(100L, LedgerKind.DEBT_LENDING, Direction.OUT, 500_000L, personId = 1L))
                existingPersonId = 1L
            } else if (kind == LedgerKind.DEBT_REPAY) {
                store.putPerson(1L, "Nguyễn Văn A")
                store.putLedger(storedRow(100L, LedgerKind.DEBT_BORROWING, Direction.IN, 500_000L, personId = 1L))
                existingPersonId = 1L
            } else {
                existingPersonId = null
            }
            val result = if (existingPersonId == null) {
                repository.confirmDraftAsDebt(draftId, kind, "  ghi chú  ", null, "  Nguyễn   Văn A ")
            } else {
                repository.confirmDraftAsDebt(draftId, kind, "  ghi chú  ", existingPersonId, null)
            }
            assertTrue("kind=$kind result=$result", result is DebtConfirmResult.Posted)
            val ledgerId = (result as DebtConfirmResult.Posted).ledgerId
            val row = store.ledger.getValue(ledgerId)
            assertEquals(kind, row.kind)
            assertEquals(kind.fixedDirection, row.direction)
            assertEquals(TransactionSource.BIDV, row.source)
            assertEquals(123_000L, row.amountVnd)
            assertEquals(9_000L + index, row.occurredAtEpochMs)
            assertEquals("ghi chú", row.note)
            assertEquals(1L, row.personId)
            assertEquals(draftId, row.draftId)
            assertNull(row.category)
            assertNull(row.transferId)
            assertEquals(if (existingPersonId == null) 1 else 2, store.ledger.size)

            val updated = store.drafts.getValue(draftId)
            assertEquals(DraftStatus.CONFIRMED, updated.status)
            assertEquals(kind.fixedDirection, updated.direction)
            assertEquals("ghi chú", updated.note)
            assertEquals(draft.amountVnd, updated.amountVnd)
            assertEquals(draft.dedupeKey, updated.dedupeKey)
            assertEquals(draft.occurredAtEpochMs, updated.occurredAtEpochMs)

            assertEquals(
                when (kind) {
                    LedgerKind.DEBT_LENDING -> 123_000L
                    LedgerKind.DEBT_COLLECT -> 500_000L - 123_000L
                    else -> 0L
                },
                receivable(store, 1L),
            )
            assertEquals(
                when (kind) {
                    LedgerKind.DEBT_BORROWING -> 123_000L
                    LedgerKind.DEBT_REPAY -> 500_000L - 123_000L
                    else -> 0L
                },
                payable(store, 1L),
            )
        }
    }

    @Test
    fun confirmResolvesExistingIdReusesNormalizedNameAndAllowsNewOnlyForLendingBorrowing() = runBlocking {
        val store = store()
        store.putPerson(7L, "Nguyễn Văn A")
        val repository = DebtTransferRepository(store)

        store.putDraft(draft(id = 1L, amountVnd = 100_000L))
        val existing = repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, 7L, null)
        assertTrue(existing is DebtConfirmResult.Posted)
        val existingRow = store.ledger.getValue((existing as DebtConfirmResult.Posted).ledgerId)
        assertEquals(7L, existingRow.personId)
        assertEquals(1L, existingRow.draftId)
        assertEquals(1, store.persons.size)

        store.putDraft(draft(id = 2L, amountVnd = 50_000L, dedupeChar = 'b'))
        val reused = repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_BORROWING, null, null, "  Nguyễn   Văn A ")
        assertTrue(reused is DebtConfirmResult.Posted)
        val reusedRow = store.ledger.getValue((reused as DebtConfirmResult.Posted).ledgerId)
        assertEquals(7L, reusedRow.personId)
        assertEquals(2L, reusedRow.draftId)
        assertEquals(1, store.persons.size)
        assertEquals(50_000L, payable(store, 7L))

        store.putDraft(draft(id = 3L, amountVnd = 10_000L, dedupeChar = 'c'))
        val created = repository.confirmDraftAsDebt(3L, LedgerKind.DEBT_LENDING, null, null, " Người  Mới ")
        assertTrue(created is DebtConfirmResult.Posted)
        val createdRow = store.ledger.getValue((created as DebtConfirmResult.Posted).ledgerId)
        assertEquals(8L, createdRow.personId)
        assertEquals(2, store.persons.size)
        assertEquals("Người Mới", store.persons.getValue(8L).name)
        assertEquals(3L, createdRow.draftId)
    }

    @Test
    fun invalidParamsAndDraftStatesAreRejectedWithoutWrites() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putPerson(7L, "Nguyễn Văn A")
        store.putDraft(draft(id = 1L, amountVnd = 100_000L))
        store.putDraft(draft(id = 2L, amountVnd = 100_000L, status = DraftStatus.SKIPPED, dedupeChar = 'b'))
        store.putDraft(draft(id = 3L, amountVnd = 0L, dedupeChar = 'c'))
        store.putDraft(draft(id = 4L, amountVnd = 100_000L, dedupeChar = 'd'))

        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_KIND),
            repository.confirmDraftAsDebt(1L, null, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_KIND),
            repository.confirmDraftAsDebt(1L, LedgerKind.INCOME, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_KIND),
            repository.confirmDraftAsDebt(1L, LedgerKind.EXPENSE, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_KIND),
            repository.confirmDraftAsDebt(1L, LedgerKind.TRANSFER, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.MISSING_PERSON),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.MISSING_PERSON),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, "   "),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.AMBIGUOUS_PERSON),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, 7L, "Other"),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.PERSON_NOT_FOUND),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, 0L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.PERSON_NOT_FOUND),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, 99L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_PERSON_NAME),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, "a".repeat(81)),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.NEW_PERSON_NOT_ALLOWED),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_COLLECT, null, null, "New"),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.NEW_PERSON_NOT_ALLOWED),
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_REPAY, null, null, "New"),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.SKIPPED),
            repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_LENDING, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.NOT_FOUND),
            repository.confirmDraftAsDebt(999L, LedgerKind.DEBT_LENDING, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_AMOUNT),
            repository.confirmDraftAsDebt(3L, LedgerKind.DEBT_LENDING, null, 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_NOTE),
            repository.confirmDraftAsDebt(4L, LedgerKind.DEBT_LENDING, "bad\u0000", 7L, null),
        )
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.INVALID_NOTE),
            repository.confirmDraftAsDebt(4L, LedgerKind.DEBT_LENDING, "a".repeat(121), 7L, null),
        )

        store.accounts.remove(TransactionSource.ZALOPAY)
        store.putDraft(draft(id = 5L, source = TransactionSource.ZALOPAY, dedupeChar = 'e'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.MISSING_ACCOUNT),
            repository.confirmDraftAsDebt(5L, LedgerKind.DEBT_LENDING, null, 7L, null),
        )

        assertTrue(store.ledger.isEmpty())
        assertEquals(1, store.persons.size)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(2L).status)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(4L).status)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(5L).status)
    }

    @Test
    fun confirmIsIdempotentAndReturnsAlreadyConfirmedOnUniqueConflict() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 100_000L))
        val first = repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, "ghi chú", null, "Nguyễn Văn A")
        assertTrue(first is DebtConfirmResult.Posted)
        val snapshotPersons = LinkedHashMap(store.persons)
        val snapshotLedger = LinkedHashMap(store.ledger)
        val snapshotDraft = store.drafts.getValue(1L)

        assertEquals(
            DebtConfirmResult.AlreadyConfirmed,
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_BORROWING, "khác", 1L, null),
        )
        assertEquals(
            DebtConfirmResult.AlreadyConfirmed,
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, "Người Khác"),
        )
        assertEquals(snapshotPersons, store.persons)
        assertEquals(snapshotLedger, store.ledger)
        assertEquals(snapshotDraft, store.drafts.getValue(1L))

        store.putPerson(5L, "Conflict Person")
        store.putLedger(
            storedRow(50L, LedgerKind.DEBT_LENDING, Direction.OUT, 100_000L, personId = 5L, draftId = 20L),
        )
        store.putDraft(draft(id = 20L, amountVnd = 10_000L, dedupeChar = 'f'))
        assertEquals(
            DebtConfirmResult.AlreadyConfirmed,
            repository.confirmDraftAsDebt(20L, LedgerKind.DEBT_LENDING, null, 5L, null),
        )
        assertEquals(1, store.persons.count { it.value.name == "Conflict Person" })
        assertTrue(store.ledger.containsKey(50L))
        assertEquals(2, store.ledger.size)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(20L).status)
    }

    @Test
    fun confirmOverpayBoundaryRejectsWithoutWrites() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putPerson(1L, "Người Vay")
        store.putPerson(2L, "Người Vay Hai")
        store.putPerson(3L, "Chủ Nợ")
        store.putPerson(4L, "Chủ Nợ Hai")
        store.putLedger(storedRow(1000L, LedgerKind.DEBT_LENDING, Direction.OUT, 500_000L, personId = 1L))
        store.putLedger(storedRow(1001L, LedgerKind.DEBT_LENDING, Direction.OUT, 500_000L, personId = 2L))
        store.putLedger(storedRow(1002L, LedgerKind.DEBT_BORROWING, Direction.IN, 300_000L, personId = 3L))
        store.putLedger(storedRow(1003L, LedgerKind.DEBT_BORROWING, Direction.IN, 300_000L, personId = 4L))

        store.putDraft(draft(id = 1L, amountVnd = 500_000L))
        val exact = repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_COLLECT, null, 1L, null)
        assertTrue(exact is DebtConfirmResult.Posted)
        assertEquals(0L, receivable(store, 1L))

        store.putDraft(draft(id = 2L, amountVnd = 1L, dedupeChar = 'b'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_COLLECT, null, 1L, null),
        )
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(2L).status)

        store.putDraft(draft(id = 3L, amountVnd = 500_001L, dedupeChar = 'c'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.confirmDraftAsDebt(3L, LedgerKind.DEBT_COLLECT, null, 2L, null),
        )
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(3L).status)

        store.putDraft(draft(id = 4L, amountVnd = 300_000L, dedupeChar = 'd'))
        val repayExact = repository.confirmDraftAsDebt(4L, LedgerKind.DEBT_REPAY, null, 3L, null)
        assertTrue(repayExact is DebtConfirmResult.Posted)
        assertEquals(0L, payable(store, 3L))
        store.putDraft(draft(id = 5L, amountVnd = 1L, dedupeChar = 'e'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.EXCEEDS_PAYABLE),
            repository.confirmDraftAsDebt(5L, LedgerKind.DEBT_REPAY, null, 3L, null),
        )
        store.putDraft(draft(id = 6L, amountVnd = 300_001L, dedupeChar = 'f'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.EXCEEDS_PAYABLE),
            repository.confirmDraftAsDebt(6L, LedgerKind.DEBT_REPAY, null, 4L, null),
        )
        assertEquals(6, store.ledger.size)
        assertEquals(4, store.persons.size)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(5L).status)
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(6L).status)
    }

    @Test
    fun confirmFaultInjectionRollsBackPersonLedgerAndDraft() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 100_000L))

        store.failInsertDebtPosting = true
        assertEquals(
            DebtConfirmResult.Failed,
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, "Rollback Person"),
        )
        assertTrue(store.persons.isEmpty())
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)

        store.failInsertDebtPosting = false
        store.markDraftConfirmedResult = 0
        assertEquals(
            DebtConfirmResult.Failed,
            repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, null, "Rollback Person"),
        )
        assertTrue(store.persons.isEmpty())
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(1L).status)

        store.markDraftConfirmedResult = null
        store.putPerson(5L, "Existing Person")
        store.putDraft(draft(id = 2L, amountVnd = 50_000L, dedupeChar = 'b'))
        store.markDraftConfirmedResult = 0
        assertEquals(
            DebtConfirmResult.Failed,
            repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_LENDING, null, 5L, null),
        )
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.DRAFT, store.drafts.getValue(2L).status)
        assertEquals(1, store.persons.size)
    }

    @Test
    fun deleteLinkedDebtPostingSkipsDraftAtomicallyAndGuardsDependents() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 300_000L))
        val lending = repository.confirmDraftAsDebt(
            1L,
            LedgerKind.DEBT_LENDING,
            null,
            null,
            "Nguyễn Văn A",
        ) as DebtConfirmResult.Posted
        val personId = store.ledger.getValue(lending.ledgerId).personId!!
        store.putDraft(draft(id = 2L, amountVnd = 100_000L, dedupeChar = 'b'))
        repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_COLLECT, null, personId, null)
        val collectId = store.ledger.values.first { it.draftId == 2L }.id

        assertEquals(
            DeleteDebtResult.Rejected(DebtRejection.DEPENDENT_POSTINGS),
            repository.deleteDebtPosting(lending.ledgerId),
        )
        assertTrue(store.ledger.containsKey(lending.ledgerId))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)

        val deletedCollect = repository.deleteDebtPosting(collectId)
        assertTrue(deletedCollect is DeleteDebtResult.Deleted)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(2L).status)

        val deletedLending = repository.deleteDebtPosting(lending.ledgerId)
        assertTrue(deletedLending is DeleteDebtResult.Deleted)
        val deletedEntry = (deletedLending as DeleteDebtResult.Deleted).entry
        assertEquals(1L, deletedEntry.draftId)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertTrue(store.ledger.isEmpty())

        store.putPerson(9L, "Other")
        store.putLedger(
            storedRow(50L, LedgerKind.DEBT_LENDING, Direction.OUT, 10_000L, personId = 9L, draftId = 90L),
        )
        store.putDraft(draft(id = 90L, status = DraftStatus.DRAFT, dedupeChar = 'c'))
        assertEquals(
            DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE),
            repository.deleteDebtPosting(50L),
        )
        assertTrue(store.ledger.containsKey(50L))
        store.putDraft(draft(id = 90L, status = DraftStatus.SKIPPED, dedupeChar = 'c'))
        assertEquals(
            DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE),
            repository.deleteDebtPosting(50L),
        )
        store.putLedger(
            storedRow(51L, LedgerKind.DEBT_LENDING, Direction.OUT, 10_000L, personId = 9L, draftId = 91L),
        )
        assertEquals(
            DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE),
            repository.deleteDebtPosting(51L),
        )
        assertTrue(store.ledger.containsKey(50L))
        assertTrue(store.ledger.containsKey(51L))

        store.putDraft(draft(id = 30L, amountVnd = 20_000L, dedupeChar = 'd'))
        val rollbackDraft = repository.confirmDraftAsDebt(
            30L,
            LedgerKind.DEBT_LENDING,
            null,
            null,
            "Rollback Draft",
        ) as DebtConfirmResult.Posted
        store.markSkippedFromConfirmedResult = 0
        assertEquals(DeleteDebtResult.Failed, repository.deleteDebtPosting(rollbackDraft.ledgerId))
        assertTrue(store.ledger.containsKey(rollbackDraft.ledgerId))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(30L).status)
        store.markSkippedFromConfirmedResult = null

        store.deleteRowResult = 0
        assertEquals(DeleteDebtResult.Failed, repository.deleteDebtPosting(rollbackDraft.ledgerId))
        assertTrue(store.ledger.containsKey(rollbackDraft.ledgerId))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(30L).status)
        store.deleteRowResult = null

        assertTrue(repository.deleteDebtPosting(rollbackDraft.ledgerId) is DeleteDebtResult.Deleted)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(30L).status)
    }

    @Test
    fun undoDeleteLinkedDebtPostingRestoresExactRowAndDraftOrFailsCleanly() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 300_000L, direction = Direction.IN, occurredAt = 5_000L))
        val lending = repository.confirmDraftAsDebt(
            1L,
            LedgerKind.DEBT_LENDING,
            "  note  ",
            null,
            "Nguyễn Văn A",
        ) as DebtConfirmResult.Posted
        val original = store.ledger.getValue(lending.ledgerId)
        val deleted = repository.deleteDebtPosting(lending.ledgerId) as DeleteDebtResult.Deleted
        assertEquals(original, deleted.entry)
        assertNotNull(deleted.entry.draftId)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        assertFalse(store.ledger.containsKey(original.id))

        assertEquals(UndoResult.Restored, repository.undoDeleteDebtPosting(deleted.entry))
        assertEquals(original, store.ledger.getValue(original.id))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)
        assertEquals(300_000L, receivable(store, 1L))

        val secondDeleted = repository.deleteDebtPosting(original.id) as DeleteDebtResult.Deleted
        store.putLedger(storedRow(original.id, LedgerKind.INCOME, Direction.IN, 5L))
        val beforeConflict = LinkedHashMap(store.ledger)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(secondDeleted.entry))
        assertEquals(beforeConflict, store.ledger)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
        store.ledger.remove(original.id)

        store.drafts[1L] = store.drafts.getValue(1L).copy(status = DraftStatus.CONFIRMED)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(secondDeleted.entry))
        assertFalse(store.ledger.containsKey(original.id))
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)

        store.drafts[1L] = store.drafts.getValue(1L).copy(status = DraftStatus.SKIPPED)
        store.persons.remove(1L)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(secondDeleted.entry))
        assertFalse(store.ledger.containsKey(original.id))
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)
    }

    @Test
    fun undoDeleteLinkedDebtPostingFailsCleanlyWhenRestoreWouldGoNegative() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 300_000L))
        val lending = repository.confirmDraftAsDebt(
            1L,
            LedgerKind.DEBT_LENDING,
            null,
            null,
            "Nguyễn Văn A",
        ) as DebtConfirmResult.Posted
        val personId = store.ledger.getValue(lending.ledgerId).personId!!
        store.putDraft(draft(id = 2L, amountVnd = 100_000L, dedupeChar = 'b'))
        val collect = repository.confirmDraftAsDebt(
            2L,
            LedgerKind.DEBT_COLLECT,
            null,
            personId,
            null,
        ) as DebtConfirmResult.Posted

        val deletedCollect = repository.deleteDebtPosting(collect.ledgerId) as DeleteDebtResult.Deleted
        assertTrue(repository.deleteDebtPosting(lending.ledgerId) is DeleteDebtResult.Deleted)
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(2L).status)

        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(deletedCollect.entry))
        assertTrue(store.ledger.isEmpty())
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(2L).status)
    }

    @Test
    fun deleteRestoreReconfirmThenStaleUndoFailsCleanly() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 300_000L))
        val first = repository.confirmDraftAsDebt(
            1L,
            LedgerKind.DEBT_LENDING,
            null,
            null,
            "Nguyễn Văn A",
        ) as DebtConfirmResult.Posted
        val staleUndoEntry = store.ledger.getValue(first.ledgerId)
        val deleted = repository.deleteDebtPosting(first.ledgerId) as DeleteDebtResult.Deleted
        assertEquals(staleUndoEntry, deleted.entry)
        assertEquals(DraftStatus.SKIPPED, store.drafts.getValue(1L).status)

        store.drafts[1L] = store.drafts.getValue(1L).copy(status = DraftStatus.DRAFT)
        val reconfirmed = repository.confirmDraftAsDebt(1L, LedgerKind.DEBT_LENDING, null, 1L, null)
        assertTrue(reconfirmed is DebtConfirmResult.Posted)
        val reconfirmedRow = store.ledger.getValue((reconfirmed as DebtConfirmResult.Posted).ledgerId)
        assertNotNull(reconfirmedRow.draftId)
        assertEquals(DraftStatus.CONFIRMED, store.drafts.getValue(1L).status)

        val ledgerSnapshot = LinkedHashMap(store.ledger)
        val draftSnapshot = store.drafts.getValue(1L)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(staleUndoEntry))
        assertEquals(ledgerSnapshot, store.ledger)
        assertEquals(draftSnapshot, store.drafts.getValue(1L))
    }

    @Test
    fun draftLinkedLendingCountsTowardLaterCollectGuard() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        store.putDraft(draft(id = 1L, amountVnd = 300_000L))
        val lending = repository.confirmDraftAsDebt(
            1L,
            LedgerKind.DEBT_LENDING,
            null,
            null,
            "Nguyễn Văn A",
        ) as DebtConfirmResult.Posted
        val personId = store.ledger.getValue(lending.ledgerId).personId!!
        assertNotNull(store.ledger.getValue(lending.ledgerId).draftId)
        val listed = store.listLedgerEntriesForPerson(personId)
        assertEquals(1, listed.size)
        assertEquals(lending.ledgerId, listed.single().id)

        store.putDraft(draft(id = 2L, amountVnd = 300_001L, dedupeChar = 'b'))
        assertEquals(
            DebtConfirmResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.confirmDraftAsDebt(2L, LedgerKind.DEBT_COLLECT, null, personId, null),
        )
        store.putDraft(draft(id = 3L, amountVnd = 200_000L, dedupeChar = 'c'))
        assertTrue(
            repository.confirmDraftAsDebt(3L, LedgerKind.DEBT_COLLECT, null, personId, null) is
                DebtConfirmResult.Posted,
        )
        assertEquals(100_000L, receivable(store, personId))
    }
}
