package vn.sothuchi.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.TransactionSource

class DraftCardStateTest {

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

    @Test
    fun initialLoadUsesStoredDraftDirectionAndNote() {
        val empty = DraftCardState.forDraft(draft(id = 1L, direction = Direction.OUT, note = null))
        assertEquals(Direction.OUT, empty.direction)
        assertEquals("", empty.noteText)
        assertEquals(DraftCardState.ConfirmValues(Direction.OUT, null), empty.confirmValues())

        val withNote = DraftCardState.forDraft(draft(id = 2L, direction = Direction.IN, note = "stored note"))
        assertEquals(Direction.IN, withNote.direction)
        assertEquals("stored note", withNote.noteText)
        assertEquals(DraftCardState.ConfirmValues(Direction.IN, "stored note"), withNote.confirmValues())
    }

    @Test
    fun editedDraftDirectionAndNoteSyncIntoCardAndConfirmUsesEditedValues() {
        val original = draft(id = 1L, direction = Direction.OUT, note = null)
        val card = DraftCardState.forDraft(original)
        val edited = original.copy(direction = Direction.IN, note = "edited note")

        val synced = card.syncFrom(edited)

        assertEquals(Direction.IN, synced.direction)
        assertEquals("edited note", synced.noteText)
        val confirm = requireNotNull(synced.confirmValues())
        assertEquals(Direction.IN, confirm.direction)
        assertEquals("edited note", confirm.note)
        assertNotEquals(DraftCardState.ConfirmValues(Direction.OUT, null), confirm)

        // Undoing the draft edit restores stored values into the card as well.
        val restored = synced.syncFrom(original)
        assertEquals(Direction.OUT, restored.direction)
        assertEquals("", restored.noteText)
    }

    @Test
    fun unsavedSelectionPersistsOnUnrelatedRecomposeAndAmountOnlyChanges() {
        val stored = draft(id = 7L, direction = Direction.OUT, note = null, amountVnd = 120_000L)
        val card = DraftCardState.forDraft(stored)
            .selectDirection(Direction.IN)
            .editNoteText("  unsaved   note  ")

        // Same stored draft re-emitted after unrelated recomposition.
        assertEquals(card, card.syncFrom(stored.copy()))

        // Amount-only edit leaves stored direction/note untouched, so unsaved working state stays.
        val amountEdited = card.syncFrom(stored.copy(amountVnd = 88_000L))
        assertEquals(card, amountEdited)
        assertEquals(Direction.IN, amountEdited.direction)
        assertEquals("  unsaved   note  ", amountEdited.noteText)
        assertEquals(DraftCardState.ConfirmValues(Direction.IN, "unsaved note"), amountEdited.confirmValues())
    }

    @Test
    fun workingStateRemainsPerCard() {
        val first = DraftCardState.forDraft(draft(id = 1L, direction = Direction.OUT, note = null))
            .selectDirection(Direction.IN)
            .editNoteText("first card")
        val second = DraftCardState.forDraft(draft(id = 2L, direction = Direction.OUT, note = null))

        // A different draft passed to a card state is ignored; cards stay independent.
        assertEquals(first, first.syncFrom(draft(id = 2L, direction = Direction.IN, note = "other")))
        assertEquals("", second.noteText)
        assertEquals(Direction.OUT, second.direction)
        assertEquals("first card", first.noteText)
    }

    @Test
    fun rejectedNoteHasNoConfirmValues() {
        val card = DraftCardState.forDraft(draft(id = 1L)).editNoteText("bad\u0000note")
        assertNull(card.confirmValues())
    }
}
