package vn.sothuchi.ui

import vn.sothuchi.domain.DebtProjection
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.PersonInputResolution
import vn.sothuchi.domain.PersonInputResolver
import vn.sothuchi.domain.allowsNewPerson

/**
 * Immutable working state for one inbox draft card (6-way kind chip, optional person input and
 * one-line note input).
 *
 * [boundDirection]/[boundNote] are the stored draft values this state was last initialized or
 * synced from. [syncFrom] adopts stored draft values only when they changed (for example after
 * editing the draft or undo), so unrelated recompositions and draft re-emissions keep the user's
 * unsaved kind/person/note changes. Pure Kotlin so binding/reset/payload logic is JVM-testable.
 */
data class DraftCardState(
    val draftId: Long,
    val direction: Direction,
    val noteText: String,
    val boundDirection: Direction,
    val boundNote: String?,
    val kind: LedgerKind = LedgerKind.legacyKindFor(direction),
    val personText: String = "",
) {
    fun selectDirection(newDirection: Direction): DraftCardState =
        copy(direction = newDirection, kind = LedgerKind.legacyKindFor(newDirection))

    fun selectKind(newKind: LedgerKind): DraftCardState {
        if (!newKind.isSelectableDraftKind()) return this
        val fixedDirection = newKind.fixedDirection ?: return this
        return copy(kind = newKind, direction = fixedDirection)
    }

    fun editNoteText(newNoteText: String): DraftCardState = copy(noteText = newNoteText)

    fun editPersonText(newPersonText: String): DraftCardState = copy(personText = newPersonText)

    fun syncFrom(draft: DraftRecord): DraftCardState {
        if (draft.id != draftId) return this
        if (draft.direction == boundDirection && draft.note == boundNote) return this
        return forDraft(draft)
    }

    fun normalizedNote(): NoteNormalization = NoteNormalizer.normalize(noteText)

    /**
     * Arguments passed to plain confirm: the card's chosen direction and normalized note, or null
     * when the note input is currently rejected.
     */
    fun confirmValues(): ConfirmValues? = when (val normalized = normalizedNote()) {
        is NoteNormalization.Rejected -> null
        is NoteNormalization.Accepted -> ConfirmValues(direction, normalized.note)
    }

    fun personResolution(debts: List<PersonDebt>): PersonInputResolution =
        PersonInputResolver.resolve(personText, debts, kind.allowsNewPerson())

    /**
     * Arguments passed to debt confirm, or null when the note is rejected, the person input is
     * not resolvable for this kind, or the amount would exceed remaining for collect/repay.
     */
    fun debtValues(debts: List<PersonDebt>, amountVnd: Long): DebtConfirmValues? {
        if (!kind.isDebt || amountVnd <= 0L) return null
        val note = when (val normalized = normalizedNote()) {
            is NoteNormalization.Rejected -> return null
            is NoteNormalization.Accepted -> normalized.note
        }
        return when (val resolution = personResolution(debts)) {
            is PersonInputResolution.Existing -> {
                val person = resolution.person
                if (DebtProjection.exceeds(kind, person, amountVnd)) return null
                if (DebtProjection.remainingAfter(kind, person, amountVnd) == null) return null
                DebtConfirmValues(kind, note, person.personId, null)
            }
            is PersonInputResolution.New -> {
                if (!kind.allowsNewPerson()) return null
                DebtConfirmValues(kind, note, null, resolution.normalizedName)
            }
            is PersonInputResolution.Invalid -> null
        }
    }

    fun toSavedList(): List<Any> = listOf(
        draftId,
        direction.name,
        noteText,
        boundDirection.name,
        boundNote != null,
        boundNote.orEmpty(),
        kind.name,
        personText,
    )

    data class ConfirmValues(val direction: Direction, val note: String?)

    data class DebtConfirmValues(
        val kind: LedgerKind,
        val note: String?,
        val existingPersonId: Long?,
        val newPersonName: String?,
    )

    companion object {
        fun forDraft(draft: DraftRecord): DraftCardState = DraftCardState(
            draftId = draft.id,
            direction = draft.direction,
            noteText = draft.note.orEmpty(),
            boundDirection = draft.direction,
            boundNote = draft.note,
            kind = LedgerKind.legacyKindFor(draft.direction),
            personText = "",
        )

        fun fromSavedList(saved: List<Any>): DraftCardState? {
            if (saved.size != 8) return null
            val draftId = saved[0] as? Long ?: return null
            val direction = directionFromName(saved[1] as? String ?: return null) ?: return null
            val noteText = saved[2] as? String ?: return null
            val boundDirection = directionFromName(saved[3] as? String ?: return null) ?: return null
            val hasBoundNote = saved[4] as? Boolean ?: return null
            val boundNoteRaw = saved[5] as? String ?: return null
            val kind = (saved[6] as? String)?.let { LedgerKind.fromStorageKey(it) } ?: return null
            if (!kind.isSelectableDraftKind()) return null
            val personText = saved[7] as? String ?: return null
            return DraftCardState(
                draftId = draftId,
                direction = direction,
                noteText = noteText,
                boundDirection = boundDirection,
                boundNote = if (hasBoundNote) boundNoteRaw else null,
                kind = kind,
                personText = personText,
            )
        }

        private fun directionFromName(name: String): Direction? =
            Direction.entries.firstOrNull { it.name == name }
    }
}

internal fun LedgerKind.isSelectableDraftKind(): Boolean =
    this == LedgerKind.INCOME || this == LedgerKind.EXPENSE || isDebt
