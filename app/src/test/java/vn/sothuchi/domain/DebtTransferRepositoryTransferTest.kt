package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtTransferRepositoryTransferTest {

    private fun store(): FakeDebtTransferStore =
        FakeDebtTransferStore().apply {
            seedAccounts()
            accounts[TransactionSource.VCB] = Account(TransactionSource.VCB, 1_000_000L)
        }

    private fun row(
        id: Long,
        source: TransactionSource = TransactionSource.VCB,
        amount: Long = 200_000L,
        direction: Direction = Direction.OUT,
        kind: LedgerKind = LedgerKind.TRANSFER,
        occurredAt: Long = 5_000L,
        note: String? = "syn transfer",
        category: BasicCategory? = null,
        draftId: Long? = null,
        personId: Long? = null,
        transferId: Long? = id,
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

    @Test
    fun transferWithoutFeeCreatesTwoLegsAnchoredByOutLegId() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        val result = repository.addTransfer(
            TransactionSource.VCB, TransactionSource.BIDV, 200_000L, null, 5_000L, "  chuyen  ",
        )
        assertTrue(result is AddTransferResult.Added)
        val added = result as AddTransferResult.Added
        assertEquals(2, added.legCount)
        assertEquals(2, store.ledger.size)
        val anchor = store.ledger.getValue(added.transferId)
        assertEquals(LedgerKind.TRANSFER, anchor.kind)
        assertEquals(Direction.OUT, anchor.direction)
        assertEquals(TransactionSource.VCB, anchor.source)
        assertEquals(200_000L, anchor.amountVnd)
        assertEquals(5_000L, anchor.occurredAtEpochMs)
        assertEquals("chuyen", anchor.note)
        assertEquals(anchor.id, anchor.transferId)
        assertNull(anchor.personId)
        assertNull(anchor.category)
        assertNull(anchor.draftId)

        val leg = store.ledger.values.single { it.id != anchor.id }
        assertEquals(LedgerKind.TRANSFER, leg.kind)
        assertEquals(Direction.IN, leg.direction)
        assertEquals(TransactionSource.BIDV, leg.source)
        assertEquals(200_000L, leg.amountVnd)
        assertEquals(5_000L, leg.occurredAtEpochMs)
        assertEquals("chuyen", leg.note)
        assertEquals(anchor.id, leg.transferId)
        assertNull(leg.personId)
        assertNull(leg.category)
        assertNull(leg.draftId)

        assertEquals(800_000L, store.derivedFor(TransactionSource.VCB))
        assertEquals(200_000L, store.derivedFor(TransactionSource.BIDV))
        assertEquals(0L, store.derivedFor(TransactionSource.ZALOPAY))
        val entries = store.ledger.values.map { it.toLedger() }
        val cashflow = CashflowSummary.summarize(entries)
        assertEquals(0L, cashflow.incomeVnd)
        assertEquals(0L, cashflow.expenseVnd)
    }

    @Test
    fun transferWithFeeCreatesSeparateLinkedExpenseRow() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        val added = repository.addTransfer(
            TransactionSource.VCB, TransactionSource.ZALOPAY, 200_000L, 5_500L, 6_000L, "chuyen phi",
        ) as AddTransferResult.Added
        assertEquals(3, added.legCount)
        assertEquals(3, store.ledger.size)
        val fee = store.ledger.values.single { it.kind == LedgerKind.EXPENSE }
        assertEquals(Direction.OUT, fee.direction)
        assertEquals(TransactionSource.VCB, fee.source)
        assertEquals(5_500L, fee.amountVnd)
        assertEquals(6_000L, fee.occurredAtEpochMs)
        assertEquals("chuyen phi", fee.note)
        assertEquals(added.transferId, fee.transferId)
        assertNull(fee.personId)
        assertNull(fee.category)
        assertNull(fee.draftId)
        assertEquals(2, store.ledger.values.count { it.kind == LedgerKind.TRANSFER })

        assertEquals(1_000_000L - 200_000L - 5_500L, store.derivedFor(TransactionSource.VCB))
        assertEquals(200_000L, store.derivedFor(TransactionSource.ZALOPAY))
        val cashflow = CashflowSummary.summarize(store.ledger.values.map { it.toLedger() })
        assertEquals(0L, cashflow.incomeVnd)
        assertEquals(5_500L, cashflow.expenseVnd)
    }

    @Test
    fun zeroOrBlankFeeCreatesNoFeeRow() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val zero = repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 0L, 1L, null)
        assertTrue(zero is AddTransferResult.Added)
        assertEquals(2, (zero as AddTransferResult.Added).legCount)
        assertEquals(2, store.ledger.size)

        val nullFee = repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 2L, null)
        assertTrue(nullFee is AddTransferResult.Added)
        assertEquals(2, (nullFee as AddTransferResult.Added).legCount)
        assertEquals(4, store.ledger.size)
        assertEquals(0, store.ledger.values.count { it.kind == LedgerKind.EXPENSE })
    }

    @Test
    fun invalidTransferInputsAreRejectedWithoutWrites() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT),
            repository.addTransfer(null, TransactionSource.BIDV, 100L, null, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT),
            repository.addTransfer(TransactionSource.VCB, null, 100L, null, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.SAME_ACCOUNT),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.VCB, 100L, null, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_AMOUNT),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 0L, null, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_AMOUNT),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, -1L, null, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_FEE),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, -1L, 1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_TIME),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, -1L, null),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_NOTE),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 1L, "a".repeat(121)),
        )
        assertEquals(
            AddTransferResult.Rejected(TransferRejection.INVALID_NOTE),
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 1L, "bad\u0000"),
        )
        assertTrue(store.ledger.isEmpty())
        assertEquals(0, store.transactionCount)

        val missingAccountStore = FakeDebtTransferStore().apply {
            seedAccounts(mapOf(TransactionSource.VCB to 0L))
        }
        val missingAccountResult = DebtTransferRepository(missingAccountStore).addTransfer(
            TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 1L, null,
        )
        assertEquals(AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT), missingAccountResult)
        assertTrue(missingAccountStore.ledger.isEmpty())
    }

    @Test
    fun faultAtAnchorUpdateLegOrFeeRollsBackAllRows() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        store.setTransferAnchorIdResult = 0
        assertEquals(
            AddTransferResult.Failed,
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 5L, 1L, null),
        )
        assertTrue(store.ledger.isEmpty())
        store.setTransferAnchorIdResult = null

        store.failInsertTransferLeg = true
        assertEquals(
            AddTransferResult.Failed,
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 5L, 1L, null),
        )
        assertTrue(store.ledger.isEmpty())
        store.failInsertTransferLeg = false

        store.failInsertTransferFee = true
        assertEquals(
            AddTransferResult.Failed,
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 5L, 1L, null),
        )
        assertTrue(store.ledger.isEmpty())
        store.failInsertTransferFee = false

        store.failInsertTransferAnchor = true
        assertEquals(
            AddTransferResult.Failed,
            repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 1L, null),
        )
        assertTrue(store.ledger.isEmpty())
    }

    @Test
    fun deleteTransferGroupRemovesTwoOrThreeRowsFromAnyRowId() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        val noFee = repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, null, 1L, null) as AddTransferResult.Added
        val legId = store.ledger.values.single { it.id != noFee.transferId }.id
        val deletedByLeg = repository.deleteTransferGroup(legId)
        assertTrue(deletedByLeg is DeleteTransferResult.Deleted)
        val deleted = deletedByLeg as DeleteTransferResult.Deleted
        assertEquals(noFee.transferId, deleted.transferId)
        assertEquals(2, deleted.rows.size)
        assertEquals(listOf(noFee.transferId, legId), deleted.rows.map { it.id })
        assertTrue(store.ledger.isEmpty())

        val withFee = repository.addTransfer(TransactionSource.VCB, TransactionSource.ZALOPAY, 100L, 7L, 2L, null) as AddTransferResult.Added
        val feeId = store.ledger.values.single { it.kind == LedgerKind.EXPENSE }.id
        val deletedByFee = repository.deleteTransferGroup(feeId) as DeleteTransferResult.Deleted
        assertEquals(withFee.transferId, deletedByFee.transferId)
        assertEquals(3, deletedByFee.rows.size)
        assertTrue(store.ledger.isEmpty())
        assertEquals(1_000_000L, store.derivedFor(TransactionSource.VCB))
    }

    @Test
    fun deleteTransferGroupRejectsMissingNonTransferAndMalformedGroups() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)

        assertEquals(
            DeleteTransferResult.Rejected(TransferRejection.NOT_FOUND),
            repository.deleteTransferGroup(99L),
        )
        store.putLedger(row(1L, kind = LedgerKind.INCOME, transferId = null))
        assertEquals(
            DeleteTransferResult.Rejected(TransferRejection.INVALID_STATE),
            repository.deleteTransferGroup(1L),
        )
        store.ledger.clear()

        val malformedGroups = listOf(
            // anchor alone (missing IN leg)
            listOf(row(10L)),
            // IN leg has different amount
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, amount = 1L, transferId = 10L),
            ),
            // IN leg same account as anchor
            listOf(
                row(10L),
                row(11L, source = TransactionSource.VCB, direction = Direction.IN, transferId = 10L),
            ),
            // IN leg different time
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, occurredAt = 9L, transferId = 10L),
            ),
            // IN leg different note
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, note = "other", transferId = 10L),
            ),
            // two IN legs
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, source = TransactionSource.ZALOPAY, direction = Direction.IN, transferId = 10L),
            ),
            // two fees
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, kind = LedgerKind.EXPENSE, amount = 5L, transferId = 10L),
                row(13L, kind = LedgerKind.EXPENSE, amount = 6L, transferId = 10L),
            ),
            // fee from wrong account
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, source = TransactionSource.BIDV, kind = LedgerKind.EXPENSE, amount = 5L, transferId = 10L),
            ),
            // fee with category metadata
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, kind = LedgerKind.EXPENSE, amount = 5L, category = BasicCategory.OTHER, transferId = 10L),
            ),
            // fee with different note
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, kind = LedgerKind.EXPENSE, amount = 5L, note = "other", transferId = 10L),
            ),
            // extra unrelated kind referencing group id
            listOf(
                row(10L),
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
                row(12L, kind = LedgerKind.INCOME, direction = Direction.IN, transferId = 10L),
            ),
            // anchor does not self-reference (group key 10 has no row with id 10)
            listOf(
                row(11L, source = TransactionSource.BIDV, direction = Direction.IN, transferId = 10L),
            ),
        )
        malformedGroups.forEachIndexed { index, rows ->
            store.ledger.clear()
            rows.forEach { store.putLedger(it) }
            val result = repository.deleteTransferGroup(rows.first().id)
            assertEquals("case=$index", DeleteTransferResult.Rejected(TransferRejection.INVALID_STATE), result)
            assertEquals("case=$index", rows.associateBy { it.id }, store.ledger.toMap())
        }
    }

    @Test
    fun deleteTransferGroupRollsBackWhenDeleteCountMismatches() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val added = repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 5L, 1L, null) as AddTransferResult.Added
        val before = LinkedHashMap(store.ledger)
        store.deleteRowsResult = 2
        assertEquals(DeleteTransferResult.Failed, repository.deleteTransferGroup(added.transferId))
        assertEquals(before, store.ledger)
    }

    @Test
    fun undoDeleteTransferGroupRestoresExactRowsIncludingAnchorSelfLink() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val added = repository.addTransfer(TransactionSource.VCB, TransactionSource.ZALOPAY, 100L, 7L, 1L, "note") as AddTransferResult.Added
        val before = LinkedHashMap(store.ledger)
        val deleted = repository.deleteTransferGroup(added.transferId) as DeleteTransferResult.Deleted
        assertTrue(store.ledger.isEmpty())
        assertEquals(3, deleted.rows.size)

        assertEquals(UndoResult.Restored, repository.undoDeleteTransferGroup(deleted.rows))
        assertEquals(before, store.ledger)
        assertEquals(added.transferId, store.ledger.getValue(added.transferId).transferId)
    }

    @Test
    fun undoDeleteTransferGroupFailsCleanlyOnConflictWithNoPartialState() = runBlocking {
        val store = store()
        val repository = DebtTransferRepository(store)
        val added = repository.addTransfer(TransactionSource.VCB, TransactionSource.BIDV, 100L, 5L, 1L, null) as AddTransferResult.Added
        val deleted = repository.deleteTransferGroup(added.transferId) as DeleteTransferResult.Deleted
        val legRow = deleted.rows.first { it.kind == LedgerKind.TRANSFER && it.id != added.transferId }
        store.putLedger(row(legRow.id, source = TransactionSource.ZALOPAY, kind = LedgerKind.INCOME, direction = Direction.IN, transferId = null))
        val before = LinkedHashMap(store.ledger)
        assertEquals(UndoResult.Failed, repository.undoDeleteTransferGroup(deleted.rows))
        assertEquals(before, store.ledger)

        store.ledger.clear()
        store.failAllExactIds.add(legRow.id)
        assertEquals(UndoResult.Failed, repository.undoDeleteTransferGroup(deleted.rows))
        assertTrue(store.ledger.isEmpty())

        val invalidRows = deleted.rows.drop(1)
        assertEquals(UndoResult.Failed, repository.undoDeleteTransferGroup(invalidRows))
        assertTrue(store.ledger.isEmpty())
    }

    private fun LedgerStoredEntry.toLedger() = LedgerEntry(
        id, source, amountVnd, direction, occurredAtEpochMs, note, category, kind, personId, transferId,
    )
}
