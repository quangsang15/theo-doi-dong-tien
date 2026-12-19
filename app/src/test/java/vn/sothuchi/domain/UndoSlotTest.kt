package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UndoSlotTest {

    private fun ledger(id: Long = 1L) = LedgerStoredEntry(
        id = id,
        source = TransactionSource.VCB,
        amountVnd = 10_000L,
        direction = Direction.OUT,
        occurredAtEpochMs = 1_000L,
        note = null,
        category = BasicCategory.OTHER,
        draftId = null,
    )

    private fun draft(id: Long = 1L) = DraftRecord(
        id = id,
        source = TransactionSource.BIDV,
        amountVnd = 20_000L,
        direction = Direction.IN,
        occurredAtEpochMs = 2_000L,
        balanceVnd = null,
        dedupeKey = "a".repeat(64),
        note = null,
        status = DraftStatus.DRAFT,
    )

    @Test
    fun slotStartsEmptyAndHoldsSingleAction() {
        val slot = UndoSlot()
        assertNull(slot.current)
        val first = UndoAction.RestoreDeletedLedger(ledger())
        slot.record(first)
        assertEquals(first, slot.current)
    }

    @Test
    fun newActionReplacesPreviousAction() {
        val slot = UndoSlot()
        slot.record(UndoAction.RestoreDeletedLedger(ledger(1L)))
        val second = UndoAction.RestoreEditedDraft(draft(2L))
        slot.record(second)
        assertEquals(second, slot.current)
    }

    @Test
    fun clearRemovesAction() {
        val slot = UndoSlot()
        slot.record(UndoAction.RestoreSkippedDraft(9L))
        slot.clear()
        assertNull(slot.current)
    }

    @Test
    fun undoActionsIncludeD3RestoreVariants() {
        val slot = UndoSlot()
        val debt = UndoAction.RestoreDeletedDebtPosting(ledger(20L).copy(kind = LedgerKind.DEBT_LENDING, personId = 3L))
        slot.record(debt)
        assertEquals(debt, slot.current)
        val transfer = UndoAction.RestoreDeletedTransferGroup(
            transferId = 30L,
            rows = listOf(
                ledger(30L).copy(kind = LedgerKind.TRANSFER, transferId = 30L),
                ledger(31L).copy(kind = LedgerKind.TRANSFER, transferId = 30L, direction = Direction.IN),
            ),
        )
        slot.record(transfer)
        assertEquals(transfer, slot.current)
    }

    @Test
    fun allActionKindsCanBeRecorded() {
        val actions = listOf(
            UndoAction.RestoreEditedLedger(ledger()),
            UndoAction.RestoreDeletedLedger(ledger()),
            UndoAction.RestoreEditedDraft(draft()),
            UndoAction.RestoreDeletedDraft(draft()),
            UndoAction.RestoreSkippedDraft(5L),
            UndoAction.SkipDraft(5L),
        )
        val slot = UndoSlot()
        actions.forEach { action ->
            slot.record(action)
            assertEquals(action, slot.current)
        }
    }
}
