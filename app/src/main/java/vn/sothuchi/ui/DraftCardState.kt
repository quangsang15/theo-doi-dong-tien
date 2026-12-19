package vn.sothuchi.ui

import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer

/**
 * Immutable working state for one inbox draft card (direction chip + one-line note input).
 *
 * [boundDirection]/[boundNote] are the stored draft values this state was last initialized or
 * synced from. [syncFrom] adopts stored draft values only when they changed (for example after
 * editing the draft or undo), so unrelated recompositions and draft re-emissions keep the user's
 * unsaved chip selection and note text. Pure Kotlin so the binding/reset logic is JVM-testable.
 */
data class DraftCardState(
    val draftId: Long,
    val direction: Direction,
    val noteText: String,
    val boundDirection: Direction,
    val boundNote: String?,
) {
    fun selectDirection(newDirection: Direction): DraftCardState = copy(direction = newDirection)

    fun editNoteText(newNoteText: String): DraftCardState = copy(noteText = newNoteText)

    fun syncFrom(draft: DraftRecord): DraftCardState {
        if (draft.id != draftId) return this
        if (draft.direction == boundDirection && draft.note == boundNote) return this
        return forDraft(draft)
    }

    fun normalizedNote(): NoteNormalization = NoteNormalizer.normalize(noteText)

    /**
     * Arguments passed to confirm: the card's chosen direction and normalized note, or null when
     * the note input is currently rejected.
     */
    fun confirmValues(): ConfirmValues? = when (val normalized = normalizedNote()) {
        is NoteNormalization.Rejected -> null
        is NoteNormalization.Accepted -> ConfirmValues(direction, normalized.note)
    }

    data class ConfirmValues(val direction: Direction, val note: String?)

    companion object {
        fun forDraft(draft: DraftRecord): DraftCardState = DraftCardState(
            draftId = draft.id,
            direction = draft.direction,
            noteText = draft.note.orEmpty(),
            boundDirection = draft.direction,
            boundNote = draft.note,
        )
    }
}
