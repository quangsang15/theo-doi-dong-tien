package vn.sothuchi.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.TransactionSource

class DraftCardStateD4Test {

    private fun draft(
        id: Long = 1L,
        direction: Direction = Direction.OUT,
        note: String? = null,
        amountVnd: Long = 120_000L,
    ) = DraftRecord(
        id = id,
        source = TransactionSource.VCB,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = 1_700_000_000_000L,
        balanceVnd = 1_000_000L,
        dedupeKey = id.toString(16).padStart(64, '0'),
        note = note,
        status = DraftStatus.DRAFT,
    )

    private val debts = listOf(
        PersonDebt(personId = 1L, name = "Nguyễn Văn A", receivableVnd = 500_000L, payableVnd = 0L),
        PersonDebt(personId = 2L, name = "Trần B", receivableVnd = 0L, payableVnd = 300_000L),
        PersonDebt(personId = 3L, name = "Lê Văn C", receivableVnd = 0L, payableVnd = 0L),
    )

    @Test
    fun defaultKindFollowsStoredDirection() {
        val out = DraftCardState.forDraft(draft(direction = Direction.OUT))
        assertEquals(LedgerKind.EXPENSE, out.kind)
        assertEquals(Direction.OUT, out.direction)
        assertEquals("", out.personText)
        val inCard = DraftCardState.forDraft(draft(id = 2L, direction = Direction.IN))
        assertEquals(LedgerKind.INCOME, inCard.kind)
        assertEquals(Direction.IN, inCard.direction)
    }

    @Test
    fun selectDirectionAndSelectKindCoverAllSixChoicesAndFixedDirections() {
        val base = DraftCardState.forDraft(draft())
        assertEquals(LedgerKind.INCOME, base.selectDirection(Direction.IN).kind)
        assertEquals(LedgerKind.EXPENSE, base.selectDirection(Direction.OUT).kind)

        val expectations = listOf(
            LedgerKind.INCOME to Direction.IN,
            LedgerKind.EXPENSE to Direction.OUT,
            LedgerKind.DEBT_LENDING to Direction.OUT,
            LedgerKind.DEBT_BORROWING to Direction.IN,
            LedgerKind.DEBT_COLLECT to Direction.IN,
            LedgerKind.DEBT_REPAY to Direction.OUT,
        )
        expectations.forEach { (kind, direction) ->
            val selected = base.selectKind(kind)
            assertEquals(kind, selected.kind)
            assertEquals(direction, selected.direction)
        }
        assertEquals(base, base.selectKind(LedgerKind.TRANSFER))
    }

    @Test
    fun debtValuesResolveExistingPersonAndRejectOverpay() {
        val lending = DraftCardState.forDraft(draft(amountVnd = 200_000L))
            .selectKind(LedgerKind.DEBT_LENDING)
            .editPersonText("  Nguyễn   Văn A ")
        assertEquals(
            DraftCardState.DebtConfirmValues(LedgerKind.DEBT_LENDING, null, 1L, null),
            lending.debtValues(debts, 200_000L),
        )
        val collect = lending.selectKind(LedgerKind.DEBT_COLLECT)
        assertEquals(
            DraftCardState.DebtConfirmValues(LedgerKind.DEBT_COLLECT, null, 1L, null),
            collect.debtValues(debts, 500_000L),
        )
        assertNull(collect.debtValues(debts, 500_001L))
        assertNull(collect.editPersonText("Lê Văn C").debtValues(debts, 1L))
        val repay = DraftCardState.forDraft(draft(amountVnd = 100L))
            .selectKind(LedgerKind.DEBT_REPAY)
            .editPersonText("Trần B")
            .editNoteText("  trả   một phần ")
        assertEquals(
            DraftCardState.DebtConfirmValues(LedgerKind.DEBT_REPAY, "trả một phần", 2L, null),
            repay.debtValues(debts, 100L),
        )
        assertNull(repay.debtValues(debts, 300_001L))
    }

    @Test
    fun newPersonOnlyAllowedForLendingAndBorrowingAndUnmatchedCollectRepayBlocked() {
        val lending = DraftCardState.forDraft(draft())
            .selectKind(LedgerKind.DEBT_LENDING)
            .editPersonText(" Người  Mới ")
        assertEquals(
            DraftCardState.DebtConfirmValues(LedgerKind.DEBT_LENDING, null, null, "Người Mới"),
            lending.debtValues(debts, 100_000L),
        )
        val borrowing = lending.selectKind(LedgerKind.DEBT_BORROWING)
        assertEquals(
            DraftCardState.DebtConfirmValues(LedgerKind.DEBT_BORROWING, null, null, "Người Mới"),
            borrowing.debtValues(debts, 100_000L),
        )
        val collect = lending.selectKind(LedgerKind.DEBT_COLLECT)
        assertNull(collect.debtValues(debts, 100_000L))
        val repay = lending.selectKind(LedgerKind.DEBT_REPAY)
        assertNull(repay.debtValues(debts, 100_000L))
        assertNull(lending.editPersonText("   ").debtValues(debts, 100_000L))
    }

    @Test
    fun rejectedNoteOrInvalidAmountBlocksDebtValues() {
        val card = DraftCardState.forDraft(draft(amountVnd = 100_000L))
            .selectKind(LedgerKind.DEBT_LENDING)
            .editPersonText("Nguyễn Văn A")
        assertNull(card.editNoteText("bad\u0000note").debtValues(debts, 100_000L))
        assertNull(card.debtValues(debts, 0L))
        assertNull(card.debtValues(debts, -5L))
        assertNull(DraftCardState.forDraft(draft()).debtValues(debts, 100_000L))
        assertEquals(DraftCardState.ConfirmValues(Direction.OUT, null), card.confirmValues())
    }

    @Test
    fun syncFromKeepsWorkingKindAndPersonOnAmountOnlyButResetsOnStoredChange() {
        val stored = draft(id = 7L, direction = Direction.OUT, note = null, amountVnd = 120_000L)
        val edited = DraftCardState.forDraft(stored)
            .selectKind(LedgerKind.DEBT_LENDING)
            .editPersonText("Nguyễn Văn A")
            .editNoteText("  unsaved  ")
        assertEquals(edited, edited.syncFrom(stored.copy(amountVnd = 88_000L)))
        assertEquals(edited, edited.syncFrom(stored.copy()))

        val directionChanged = edited.syncFrom(stored.copy(direction = Direction.IN))
        assertEquals(LedgerKind.INCOME, directionChanged.kind)
        assertEquals("", directionChanged.personText)
        val noteChanged = edited.syncFrom(stored.copy(note = "stored edit"))
        assertEquals(LedgerKind.EXPENSE, noteChanged.kind)
        assertEquals("", noteChanged.personText)
        assertEquals("stored edit", noteChanged.noteText)
    }

    @Test
    fun saverListRoundTripsAllFieldsAndRejectsUnknownKind() {
        val state = DraftCardState.forDraft(draft(id = 9L, direction = Direction.IN, note = "old", amountVnd = 100_000L))
            .selectKind(LedgerKind.DEBT_COLLECT)
            .editPersonText("Nguyễn Văn A")
            .editNoteText("  new   note ")
        assertEquals(state, DraftCardState.fromSavedList(state.toSavedList()))

        val transferKind = state.toSavedList().toMutableList().also { it[6] = "TRANSFER" }
        assertNull(DraftCardState.fromSavedList(transferKind))
        val unknownKind = state.toSavedList().toMutableList().also { it[6] = "NOT_A_KIND" }
        assertNull(DraftCardState.fromSavedList(unknownKind))
        assertNull(DraftCardState.fromSavedList(listOf(1L)))
    }
}
