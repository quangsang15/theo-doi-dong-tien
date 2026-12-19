package vn.sothuchi.domain

/**
 * Single-level in-memory undo actions. Nothing here is persisted; the slot is lost on process
 * death and cleared/replaced by explicit user actions and import/restore.
 */
sealed interface UndoAction {
    data class RestoreEditedLedger(val previous: LedgerStoredEntry) : UndoAction
    data class RestoreDeletedLedger(val entry: LedgerStoredEntry) : UndoAction
    data class RestoreEditedDraft(val previous: DraftRecord) : UndoAction
    data class RestoreDeletedDraft(val snapshot: DraftRecord) : UndoAction
    data class RestoreSkippedDraft(val draftId: Long) : UndoAction
    data class SkipDraft(val draftId: Long) : UndoAction
    data class RestoreDeletedDebtPosting(val entry: LedgerStoredEntry) : UndoAction
    data class RestoreDeletedTransferGroup(
        val transferId: Long,
        val rows: List<LedgerStoredEntry>,
    ) : UndoAction
}

/**
 * Holds at most one undo action. Pure Kotlin so transitions are JVM-testable.
 */
class UndoSlot {
    var current: UndoAction? = null
        private set

    fun record(action: UndoAction) {
        current = action
    }

    fun clear() {
        current = null
    }
}
