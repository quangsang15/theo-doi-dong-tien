package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtTransferRepositoryDebtTest {

    private fun store(opening: Long = 1_000_000L): FakeDebtTransferStore =
        FakeDebtTransferStore().apply {
            seedAccounts()
            accounts[TransactionSource.VCB] = Account(TransactionSource.VCB, opening)
        }

    private fun ledgerEntry(
        id: Long,
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        kind: LedgerKind,
        personId: Long? = null,
        transferId: Long? = null,
        occurredAt: Long = 1_000L,
        note: String? = null,
        draftId: Long? = null,
    ) = LedgerStoredEntry(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAt,
        note = note,
        category = null,
        draftId = draftId,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    @Test
    fun lendingAndBorrowingCreatePersonAndExactlyOnePostingEach() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 500_000L, 1_234L, "  cho vay  ", null, "  Nguyễn   Văn A ",
        )
        assertTrue(lending is AddDebtResult.Added)
        val lendingAdded = lending as AddDebtResult.Added
        assertEquals(1L, lendingAdded.personId)
        assertTrue(lendingAdded.createdPerson)
        assertEquals(1, store.persons.size)
        assertEquals("Nguyễn Văn A", store.persons.getValue(1L).name)
        assertEquals(1, store.ledger.size)
        val row = store.ledger.getValue(lendingAdded.ledgerId)
        assertEquals(LedgerKind.DEBT_LENDING, row.kind)
        assertEquals(Direction.OUT, row.direction)
        assertEquals(TransactionSource.VCB, row.source)
        assertEquals(500_000L, row.amountVnd)
        assertEquals(1_234L, row.occurredAtEpochMs)
        assertEquals("cho vay", row.note)
        assertEquals(1L, row.personId)
        assertNull(row.transferId)
        assertNull(row.draftId)
        assertNull(row.category)

        val borrowing = repository.addDebtPosting(
            LedgerKind.DEBT_BORROWING, TransactionSource.VCB, 200_000L, 2_000L, null, null, "nguyễn văn a",
        )
        assertTrue(borrowing is AddDebtResult.Added)
        val borrowAdded = borrowing as AddDebtResult.Added
        // Different normalized name (case-sensitive) creates another person only if exact unique differs.
        assertTrue(borrowAdded.createdPerson)
        assertEquals(2L, borrowAdded.personId)
        val borrowRow = store.ledger.getValue(borrowAdded.ledgerId)
        assertEquals(LedgerKind.DEBT_BORROWING, borrowRow.kind)
        assertEquals(Direction.IN, borrowRow.direction)
        assertEquals(2, store.ledger.size)
        assertEquals(1_000_000L - 500_000L + 200_000L, store.derivedFor(TransactionSource.VCB))
    }

    @Test
    fun getOrCreatePersonReusesExistingNormalizedName() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        val first = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100_000L, 10L, null, null, "Nguyễn Văn A",
        ) as AddDebtResult.Added
        val second = repository.addDebtPosting(
            LedgerKind.DEBT_BORROWING, TransactionSource.VCB, 50_000L, 20L, null, null, "  Nguyễn\tVăn  A  ",
        ) as AddDebtResult.Added
        assertEquals(first.personId, second.personId)
        assertFalse(second.createdPerson)
        assertEquals(1, store.persons.size)
        assertEquals(2, store.ledger.size)
        assertEquals(first.personId, store.ledger.getValue(second.ledgerId).personId)
    }

    @Test
    fun existingPersonSelectionWritesOnePostingWithoutCreatingPerson() = runBlocking {
        val store = store()
        store.putPerson(7L, "Person Seven")
        val repository = DebtTransferRepository(store)

        val result = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.BIDV, 50_000L, 5L, null, 7L, null,
        )
        assertTrue(result is AddDebtResult.Added)
        val added = result as AddDebtResult.Added
        assertFalse(added.createdPerson)
        assertEquals(7L, added.personId)
        assertEquals(1, store.persons.size)
        assertEquals(1, store.ledger.size)
    }

    @Test
    fun invalidInputsAreRejectedWithoutWritesOrPersonCreation() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_KIND),
            repository.addDebtPosting(LedgerKind.TRANSFER, TransactionSource.VCB, 100L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_KIND),
            repository.addDebtPosting(LedgerKind.EXPENSE, TransactionSource.VCB, 100L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_KIND),
            repository.addDebtPosting(null, TransactionSource.VCB, 100L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.MISSING_ACCOUNT),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, null, 100L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_AMOUNT),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 0L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_AMOUNT),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, -5L, 1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_TIME),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, -1L, null, null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_NOTE),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, "a".repeat(121), null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_NOTE),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, "bad\u0000", null, "A"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.MISSING_PERSON),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, null, "   "),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.MISSING_PERSON),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, null, null),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.INVALID_PERSON_NAME),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, null, "a".repeat(81)),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.AMBIGUOUS_PERSON),
            repository.addDebtPosting(
                LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, 1L, "Another",
            ),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.PERSON_NOT_FOUND),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, 99L, null),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.PERSON_NOT_FOUND),
            repository.addDebtPosting(LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, 0L, null),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.NEW_PERSON_NOT_ALLOWED),
            repository.addDebtPosting(LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 100L, 1L, null, null, "New"),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.NEW_PERSON_NOT_ALLOWED),
            repository.addDebtPosting(LedgerKind.DEBT_REPAY, TransactionSource.VCB, 100L, 1L, null, null, "New"),
        )
        assertTrue(store.persons.isEmpty())
        assertTrue(store.ledger.isEmpty())

        store.accounts.remove(TransactionSource.ZALOPAY)
        val missingAccount = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.ZALOPAY, 100L, 1L, null, null, "A",
        )
        assertEquals(AddDebtResult.Rejected(DebtRejection.MISSING_ACCOUNT), missingAccount)
        assertTrue(store.persons.isEmpty())
        assertTrue(store.ledger.isEmpty())
        assertEquals(2, store.transactionCount)
    }

    @Test
    fun collectAndRepayRequireExistingPersonWithRemaining() = runBlocking {
        val store = store()
        store.putPerson(1L, "Borrower")
        val repository = DebtTransferRepository(store)

        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.addDebtPosting(LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 1L, 1L, null, 1L, null),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_PAYABLE),
            repository.addDebtPosting(LedgerKind.DEBT_REPAY, TransactionSource.VCB, 1L, 1L, null, 1L, null),
        )
        assertTrue(store.ledger.isEmpty())
        assertEquals(1, store.persons.size)
    }

    @Test
    fun partialCollectionsAccumulateAndExactPayoffIsAllowedThenExcessRejected() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 500_000L, 1L, null, null, "Borrower",
        ) as AddDebtResult.Added
        val personId = lending.personId

        assertTrue(
            repository.addDebtPosting(
                LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 200_000L, 2L, null, personId, null,
            ) is AddDebtResult.Added,
        )
        assertEquals(300_000L, remainingReceivable(store, personId))

        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.addDebtPosting(LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 300_001L, 3L, null, personId, null),
        )
        assertEquals(300_000L, remainingReceivable(store, personId))
        assertEquals(2, store.ledger.size)

        val payoff = repository.addDebtPosting(
            LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 300_000L, 4L, null, personId, null,
        )
        assertTrue(payoff is AddDebtResult.Added)
        assertEquals(0L, remainingReceivable(store, personId))
        assertEquals(LedgerKind.DEBT_COLLECT, store.ledger.getValue((payoff as AddDebtResult.Added).ledgerId).kind)
        assertEquals(Direction.IN, store.ledger.getValue(payoff.ledgerId).direction)

        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE),
            repository.addDebtPosting(LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 1L, 5L, null, personId, null),
        )
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_PAYABLE),
            repository.addDebtPosting(LedgerKind.DEBT_REPAY, TransactionSource.VCB, 1L, 5L, null, personId, null),
        )
        assertEquals(3, store.ledger.size)
    }

    @Test
    fun partialRepaymentsAccumulateOnPayableSideOnly() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val borrowing = repository.addDebtPosting(
            LedgerKind.DEBT_BORROWING, TransactionSource.VCB, 400_000L, 1L, null, null, "Lender",
        ) as AddDebtResult.Added
        val personId = borrowing.personId
        assertEquals(400_000L, remainingPayable(store, personId))
        assertTrue(
            repository.addDebtPosting(
                LedgerKind.DEBT_REPAY, TransactionSource.VCB, 150_000L, 2L, null, personId, null,
            ) is AddDebtResult.Added,
        )
        assertEquals(250_000L, remainingPayable(store, personId))
        assertEquals(0L, remainingReceivable(store, personId))
        assertEquals(
            AddDebtResult.Rejected(DebtRejection.EXCEEDS_PAYABLE),
            repository.addDebtPosting(LedgerKind.DEBT_REPAY, TransactionSource.VCB, 250_001L, 3L, null, personId, null),
        )
        assertTrue(
            repository.addDebtPosting(
                LedgerKind.DEBT_REPAY, TransactionSource.VCB, 250_000L, 4L, null, personId, null,
            ) is AddDebtResult.Added,
        )
        assertEquals(0L, remainingPayable(store, personId))
        assertEquals(3, store.ledger.size)
    }

    @Test
    fun debtCashPostingsAffectAccountBalancesButRemainingNeverDoes() = runBlocking {
        val store = store(opening = 1_000_000L)
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 1L, null, null, "A",
        ) as AddDebtResult.Added
        repository.addDebtPosting(
            LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 100_000L, 2L, null, lending.personId, null,
        )
        repository.addDebtPosting(
            LedgerKind.DEBT_BORROWING, TransactionSource.VCB, 50_000L, 3L, null, null, "B",
        )
        assertEquals(1_000_000L - 300_000L + 100_000L + 50_000L, store.derivedFor(TransactionSource.VCB))
        val entries = store.ledger.values.map {
            LedgerEntry(it.id, it.source, it.amountVnd, it.direction, it.occurredAtEpochMs, it.note, it.category, it.kind, it.personId, it.transferId)
        }
        assertEquals(0L, CashflowSummary.summarize(entries).incomeVnd)
        assertEquals(0L, CashflowSummary.summarize(entries).expenseVnd)
        assertEquals(200_000L, remainingReceivable(store, lending.personId))
    }

    @Test
    fun failedDebtPostingInsertRollsBackNewlyCreatedPerson() = runBlocking {
        val store = store()
        store.failInsertDebtPosting = true
        val repository = DebtTransferRepository(store)

        val result = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100_000L, 1L, null, null, "Rollback Person",
        )
        assertEquals(AddDebtResult.Failed, result)
        assertTrue(store.persons.isEmpty())
        assertTrue(store.ledger.isEmpty())
        assertEquals(1, store.transactionCount)
    }

    @Test
    fun deleteCollectAndRepayAllowedAndRemainingIncreases() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 1L, null, null, "A",
        ) as AddDebtResult.Added
        val collect = repository.addDebtPosting(
            LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 100_000L, 2L, null, lending.personId, null,
        ) as AddDebtResult.Added

        val deleted = repository.deleteDebtPosting(collect.ledgerId)
        assertTrue(deleted is DeleteDebtResult.Deleted)
        assertEquals(store.persons.size, 1)
        assertEquals(300_000L, remainingReceivable(store, lending.personId))
        assertFalse(store.ledger.containsKey(collect.ledgerId))
    }

    @Test
    fun deleteLendingOrBorrowingRejectedWhenDependentPostingsWouldGoNegative() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 1L, null, null, "A",
        ) as AddDebtResult.Added
        repository.addDebtPosting(
            LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 100_000L, 2L, null, lending.personId, null,
        )
        val rejectedLending = repository.deleteDebtPosting(lending.ledgerId)
        assertEquals(DeleteDebtResult.Rejected(DebtRejection.DEPENDENT_POSTINGS), rejectedLending)
        assertEquals(2, store.ledger.size)

        val borrowing = repository.addDebtPosting(
            LedgerKind.DEBT_BORROWING, TransactionSource.VCB, 200_000L, 3L, null, null, "B",
        ) as AddDebtResult.Added
        repository.addDebtPosting(
            LedgerKind.DEBT_REPAY, TransactionSource.VCB, 50_000L, 4L, null, borrowing.personId, null,
        )
        assertEquals(
            DeleteDebtResult.Rejected(DebtRejection.DEPENDENT_POSTINGS),
            repository.deleteDebtPosting(borrowing.ledgerId),
        )
        assertEquals(4, store.ledger.size)
    }

    @Test
    fun deleteLendingWithoutDependentsIsAllowed() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 1L, null, null, "A",
        ) as AddDebtResult.Added
        val deleted = repository.deleteDebtPosting(lending.ledgerId)
        assertTrue(deleted is DeleteDebtResult.Deleted)
        assertTrue(store.ledger.isEmpty())
        assertEquals(0L, remainingReceivable(store, lending.personId))
        assertEquals(1, store.persons.size)
    }

    @Test
    fun deleteRejectsMissingNonDebtRowsAndZeroRowDeleteFailure() = runBlocking {
        val store = store()
        store.putPerson(1L, "A")
        store.putLedger(ledgerEntry(10L, TransactionSource.VCB, 100L, Direction.OUT, LedgerKind.INCOME))
        store.putLedger(ledgerEntry(11L, TransactionSource.VCB, 100L, Direction.OUT, LedgerKind.TRANSFER, transferId = 11L))
        val repository = DebtTransferRepository(store)

        assertEquals(DeleteDebtResult.Rejected(DebtRejection.NOT_FOUND), repository.deleteDebtPosting(99L))
        assertEquals(DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE), repository.deleteDebtPosting(10L))
        assertEquals(DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE), repository.deleteDebtPosting(11L))
        assertTrue(store.ledger.containsKey(10L))
        assertTrue(store.ledger.containsKey(11L))

        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 100L, 1L, null, 1L, null,
        ) as AddDebtResult.Added
        store.deleteRowResult = 0
        assertEquals(DeleteDebtResult.Failed, repository.deleteDebtPosting(lending.ledgerId))
        assertTrue(store.ledger.containsKey(lending.ledgerId))
    }

    @Test
    fun undoDeleteDebtPostingRestoresExactRowFieldsAndId() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 777L, "  note  ", null, "A",
        ) as AddDebtResult.Added
        val original = store.ledger.getValue(lending.ledgerId)
        val deleted = repository.deleteDebtPosting(lending.ledgerId) as DeleteDebtResult.Deleted
        assertEquals(original, deleted.entry)
        assertFalse(store.ledger.containsKey(original.id))

        assertEquals(UndoResult.Restored, repository.undoDeleteDebtPosting(deleted.entry))
        assertEquals(original, store.ledger.getValue(original.id))
        assertEquals(300_000L, remainingReceivable(store, lending.personId))
    }

    @Test
    fun undoDeleteDebtPostingFailsCleanlyOnConflictOrNegativeRemaining() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val lending = repository.addDebtPosting(
            LedgerKind.DEBT_LENDING, TransactionSource.VCB, 300_000L, 1L, null, null, "A",
        ) as AddDebtResult.Added
        val collect = repository.addDebtPosting(
            LedgerKind.DEBT_COLLECT, TransactionSource.VCB, 100_000L, 2L, null, lending.personId, null,
        ) as AddDebtResult.Added
        val deletedCollect = repository.deleteDebtPosting(collect.ledgerId) as DeleteDebtResult.Deleted
        // A conflicting row takes the id before undo.
        store.putLedger(ledgerEntry(deletedCollect.entry.id, TransactionSource.BIDV, 5L, Direction.IN, LedgerKind.INCOME))
        val before = LinkedHashMap(store.ledger)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(deletedCollect.entry))
        assertEquals(before, store.ledger)

        // Remove the conflicting row and prove a restore causing negative remaining is rejected/rolled back.
        store.ledger.remove(deletedCollect.entry.id)
        store.ledger.remove(lending.ledgerId)
        val beforeDefense = LinkedHashMap(store.ledger)
        assertEquals(UndoResult.Failed, repository.undoDeleteDebtPosting(deletedCollect.entry))
        assertEquals(beforeDefense, store.ledger)

        // Restoring the lending row itself succeeds and restores exact fields.
        val deletedLending = ledgerEntry(
            id = lending.ledgerId,
            source = TransactionSource.VCB,
            amountVnd = 300_000L,
            direction = Direction.OUT,
            kind = LedgerKind.DEBT_LENDING,
            personId = lending.personId,
            occurredAt = 1L,
        )
        assertEquals(UndoResult.Restored, repository.undoDeleteDebtPosting(deletedLending))
        assertEquals(deletedLending, store.ledger.getValue(deletedLending.id))
    }

    private fun remainingReceivable(store: FakeDebtTransferStore, personId: Long): Long =
        DebtCalculator.receivable(personId, store.ledger.values.map { it.toLedger() })

    private fun remainingPayable(store: FakeDebtTransferStore, personId: Long): Long =
        DebtCalculator.payable(personId, store.ledger.values.map { it.toLedger() })

    private fun LedgerStoredEntry.toLedger() = LedgerEntry(
        id, source, amountVnd, direction, occurredAtEpochMs, note, category, kind, personId, transferId,
    )
}
