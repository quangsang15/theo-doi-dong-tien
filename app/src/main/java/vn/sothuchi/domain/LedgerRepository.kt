package vn.sothuchi.domain

/**
 * Orchestrates confirm/skip/opening-balance, manual entry, edit/delete/undo and restore-skip over
 * [LedgerStore]. Every mutation runs in one transaction with conditional 1-row checks; failures
 * roll back completely and never silently change balances or ledger rows.
 */
class LedgerRepository(private val store: LedgerStore) {

    suspend fun confirmDraft(
        draftId: Long,
        chosenDirection: Direction,
        rawNote: String?,
    ): ConfirmResult {
        return try {
            store.inTransaction {
                val draft = store.findDraft(draftId)
                    ?: return@inTransaction ConfirmResult.Rejected(ConfirmRejection.NOT_FOUND)
                when (draft.status) {
                    DraftStatus.CONFIRMED -> ConfirmResult.AlreadyConfirmed
                    DraftStatus.SKIPPED -> ConfirmResult.Rejected(ConfirmRejection.SKIPPED)
                    DraftStatus.DRAFT -> confirmDraftInTransaction(draft, chosenDirection, rawNote)
                }
            }
        } catch (_: Exception) {
            if (ledgerExistsForDraftSafely(draftId)) {
                ConfirmResult.AlreadyConfirmed
            } else {
                ConfirmResult.Failed
            }
        }
    }

    private suspend fun confirmDraftInTransaction(
        draft: DraftRecord,
        chosenDirection: Direction,
        rawNote: String?,
    ): ConfirmResult {
        if (draft.amountVnd <= 0L) return ConfirmResult.Rejected(ConfirmRejection.INVALID_AMOUNT)
        val normalizedNote = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return ConfirmResult.Rejected(ConfirmRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        store.findAccount(draft.source)
            ?: return ConfirmResult.Rejected(ConfirmRejection.MISSING_ACCOUNT)
        val ledgerId = store.insertLedger(
            draftId = draft.id,
            source = draft.source,
            amountVnd = draft.amountVnd,
            direction = chosenDirection,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            note = normalizedNote,
        )
        if (ledgerId <= 0L) throw IllegalStateException()
        val updatedRows = store.markDraftConfirmed(draft.id, chosenDirection, normalizedNote)
        if (updatedRows != 1) throw IllegalStateException()
        return ConfirmResult.Posted(ledgerId)
    }

    private suspend fun ledgerExistsForDraftSafely(draftId: Long): Boolean =
        try {
            store.ledgerExistsForDraft(draftId)
        } catch (_: Exception) {
            false
        }

    suspend fun skipDraft(draftId: Long): SkipResult {
        return try {
            store.inTransaction {
                val draft = store.findDraft(draftId)
                    ?: return@inTransaction SkipResult.Rejected(SkipRejection.NOT_FOUND)
                when (draft.status) {
                    DraftStatus.CONFIRMED -> SkipResult.Rejected(SkipRejection.CONFIRMED)
                    DraftStatus.SKIPPED -> SkipResult.AlreadySkipped
                    DraftStatus.DRAFT -> {
                        val updatedRows = store.markDraftSkipped(draft.id)
                        if (updatedRows != 1) throw IllegalStateException()
                        SkipResult.Skipped
                    }
                }
            }
        } catch (_: Exception) {
            SkipResult.Failed
        }
    }

    suspend fun setOpeningBalance(
        source: TransactionSource,
        valueVnd: Long,
    ): OpeningBalanceSaveResult {
        if (valueVnd < 0L) return OpeningBalanceSaveResult.Invalid
        return try {
            val updatedRows = store.updateOpeningBalance(source, valueVnd)
            if (updatedRows == 1) OpeningBalanceSaveResult.Saved else OpeningBalanceSaveResult.Failed
        } catch (_: Exception) {
            OpeningBalanceSaveResult.Failed
        }
    }

    // ---- D2.1: manual entry, edit, delete, undo, restore-skip ----

    suspend fun addManualEntry(
        source: TransactionSource,
        direction: Direction,
        category: BasicCategory,
        amountVnd: Long,
        rawNote: String?,
        occurredAtEpochMs: Long,
    ): AddEntryResult {
        if (amountVnd <= 0L) return AddEntryResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT)
        if (occurredAtEpochMs < 0L) return AddEntryResult.Rejected(LedgerMutationRejection.INVALID_TIME)
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return AddEntryResult.Rejected(LedgerMutationRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        return try {
            store.inTransaction {
                store.findAccount(source)
                    ?: return@inTransaction AddEntryResult.Rejected(LedgerMutationRejection.MISSING_ACCOUNT)
                val id = store.insertManualLedger(
                    source = source,
                    amountVnd = amountVnd,
                    direction = direction,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                    category = category,
                )
                if (id <= 0L) throw IllegalStateException()
                AddEntryResult.Added(id)
            }
        } catch (_: Exception) {
            AddEntryResult.Failed
        }
    }

    suspend fun editLedgerEntry(
        id: Long,
        source: TransactionSource,
        direction: Direction,
        category: BasicCategory?,
        amountVnd: Long,
        rawNote: String?,
        occurredAtEpochMs: Long,
    ): EditLedgerResult {
        if (amountVnd <= 0L) return EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT)
        if (occurredAtEpochMs < 0L) return EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_TIME)
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return EditLedgerResult.Rejected(LedgerMutationRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        return try {
            store.inTransaction {
                val previous = store.findLedgerById(id)
                    ?: return@inTransaction EditLedgerResult.Rejected(LedgerMutationRejection.NOT_FOUND)
                if (!previous.kind.isEditableByGeneric || previous.transferId != null) {
                    return@inTransaction EditLedgerResult.Rejected(LedgerMutationRejection.UNSUPPORTED_KIND)
                }
                store.findAccount(source)
                    ?: return@inTransaction EditLedgerResult.Rejected(LedgerMutationRejection.MISSING_ACCOUNT)
                val rows = store.updateLedger(
                    id = id,
                    source = source,
                    amountVnd = amountVnd,
                    direction = direction,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                    category = category,
                )
                if (rows != 1) throw IllegalStateException()
                EditLedgerResult.Edited(previous)
            }
        } catch (_: Exception) {
            EditLedgerResult.Failed
        }
    }

    suspend fun deleteLedgerEntry(id: Long): DeleteLedgerResult {
        return try {
            store.inTransaction {
                val previous = store.findLedgerById(id)
                    ?: return@inTransaction DeleteLedgerResult.Rejected(LedgerMutationRejection.NOT_FOUND)
                if (!previous.kind.isEditableByGeneric || previous.transferId != null) {
                    return@inTransaction DeleteLedgerResult.Rejected(LedgerMutationRejection.UNSUPPORTED_KIND)
                }
                val linkedDraftId = previous.draftId
                if (linkedDraftId != null) {
                    val draft = store.findDraft(linkedDraftId)
                    if (draft == null || draft.status != DraftStatus.CONFIRMED) {
                        throw IllegalStateException()
                    }
                    val draftRows = store.markSkippedFromConfirmed(linkedDraftId)
                    if (draftRows != 1) throw IllegalStateException()
                }
                val rows = store.deleteLedgerById(id)
                if (rows != 1) throw IllegalStateException()
                DeleteLedgerResult.Deleted(previous)
            }
        } catch (_: Exception) {
            DeleteLedgerResult.Failed
        }
    }

    suspend fun undoDeleteLedger(previous: LedgerStoredEntry): UndoResult {
        return try {
            store.inTransaction {
                store.insertLedgerExact(previous)
                val linkedDraftId = previous.draftId
                if (linkedDraftId != null) {
                    val draftRows = store.markConfirmedFromSkipped(linkedDraftId)
                    if (draftRows != 1) throw IllegalStateException()
                }
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    suspend fun undoEditLedger(previous: LedgerStoredEntry): UndoResult {
        return try {
            store.inTransaction {
                val rows = store.updateLedger(
                    id = previous.id,
                    source = previous.source,
                    amountVnd = previous.amountVnd,
                    direction = previous.direction,
                    occurredAtEpochMs = previous.occurredAtEpochMs,
                    note = previous.note,
                    category = previous.category,
                )
                if (rows != 1) throw IllegalStateException()
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    suspend fun editDraft(
        id: Long,
        amountVnd: Long,
        direction: Direction,
        rawNote: String?,
    ): EditDraftResult {
        if (amountVnd <= 0L) return EditDraftResult.Rejected(LedgerMutationRejection.INVALID_AMOUNT)
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return EditDraftResult.Rejected(LedgerMutationRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        return try {
            store.inTransaction {
                val previous = store.findDraft(id)
                    ?: return@inTransaction EditDraftResult.Rejected(LedgerMutationRejection.NOT_FOUND)
                if (previous.status != DraftStatus.DRAFT) {
                    return@inTransaction EditDraftResult.Rejected(LedgerMutationRejection.INVALID_STATE)
                }
                val rows = store.updateDraftFields(id, amountVnd, direction, note)
                if (rows != 1) throw IllegalStateException()
                EditDraftResult.Edited(previous)
            }
        } catch (_: Exception) {
            EditDraftResult.Failed
        }
    }

    suspend fun undoEditDraft(previous: DraftRecord): UndoResult {
        return try {
            store.inTransaction {
                val rows = store.updateDraftFields(
                    previous.id,
                    previous.amountVnd,
                    previous.direction,
                    previous.note,
                )
                if (rows != 1) throw IllegalStateException()
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    suspend fun deleteDraft(id: Long): DeleteDraftResult {
        return try {
            store.inTransaction {
                val previous = store.findDraft(id)
                    ?: return@inTransaction DeleteDraftResult.Rejected(LedgerMutationRejection.NOT_FOUND)
                if (previous.status != DraftStatus.DRAFT) {
                    return@inTransaction DeleteDraftResult.Rejected(LedgerMutationRejection.INVALID_STATE)
                }
                val rows = store.deleteDraftById(id)
                if (rows != 1) throw IllegalStateException()
                DeleteDraftResult.Deleted(previous)
            }
        } catch (_: Exception) {
            DeleteDraftResult.Failed
        }
    }

    suspend fun undoDeleteDraft(snapshot: DraftRecord): UndoResult {
        return try {
            store.inTransaction {
                store.insertDraftExact(snapshot)
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    suspend fun restoreSkippedDraft(id: Long): RestoreSkippedResult {
        return try {
            store.inTransaction {
                val draft = store.findDraft(id)
                    ?: return@inTransaction RestoreSkippedResult.Rejected(LedgerMutationRejection.NOT_FOUND)
                if (draft.status != DraftStatus.SKIPPED) {
                    return@inTransaction RestoreSkippedResult.Rejected(LedgerMutationRejection.INVALID_STATE)
                }
                if (store.ledgerExistsForDraft(id)) throw IllegalStateException()
                val rows = store.restoreSkippedToDraft(id)
                if (rows != 1) throw IllegalStateException()
                RestoreSkippedResult.Restored
            }
        } catch (_: Exception) {
            RestoreSkippedResult.Failed
        }
    }
}

sealed interface ConfirmResult {
    data class Posted(val ledgerEntryId: Long) : ConfirmResult
    data object AlreadyConfirmed : ConfirmResult
    data class Rejected(val reason: ConfirmRejection) : ConfirmResult
    data object Failed : ConfirmResult
}

enum class ConfirmRejection {
    NOT_FOUND,
    SKIPPED,
    INVALID_AMOUNT,
    INVALID_NOTE,
    MISSING_ACCOUNT,
}

sealed interface SkipResult {
    data object Skipped : SkipResult
    data object AlreadySkipped : SkipResult
    data class Rejected(val reason: SkipRejection) : SkipResult
    data object Failed : SkipResult
}

enum class SkipRejection {
    NOT_FOUND,
    CONFIRMED,
}

sealed interface OpeningBalanceSaveResult {
    data object Saved : OpeningBalanceSaveResult
    data object Invalid : OpeningBalanceSaveResult
    data object Failed : OpeningBalanceSaveResult
}

enum class LedgerMutationRejection {
    NOT_FOUND,
    INVALID_AMOUNT,
    INVALID_NOTE,
    INVALID_TIME,
    INVALID_STATE,
    MISSING_ACCOUNT,
    UNSUPPORTED_KIND,
}

sealed interface AddEntryResult {
    data class Added(val ledgerId: Long) : AddEntryResult
    data class Rejected(val reason: LedgerMutationRejection) : AddEntryResult
    data object Failed : AddEntryResult
}

sealed interface EditLedgerResult {
    data class Edited(val previous: LedgerStoredEntry) : EditLedgerResult
    data class Rejected(val reason: LedgerMutationRejection) : EditLedgerResult
    data object Failed : EditLedgerResult
}

sealed interface DeleteLedgerResult {
    data class Deleted(val previous: LedgerStoredEntry) : DeleteLedgerResult
    data class Rejected(val reason: LedgerMutationRejection) : DeleteLedgerResult
    data object Failed : DeleteLedgerResult
}

sealed interface EditDraftResult {
    data class Edited(val previous: DraftRecord) : EditDraftResult
    data class Rejected(val reason: LedgerMutationRejection) : EditDraftResult
    data object Failed : EditDraftResult
}

sealed interface DeleteDraftResult {
    data class Deleted(val previous: DraftRecord) : DeleteDraftResult
    data class Rejected(val reason: LedgerMutationRejection) : DeleteDraftResult
    data object Failed : DeleteDraftResult
}

sealed interface RestoreSkippedResult {
    data object Restored : RestoreSkippedResult
    data class Rejected(val reason: LedgerMutationRejection) : RestoreSkippedResult
    data object Failed : RestoreSkippedResult
}

sealed interface UndoResult {
    data object Restored : UndoResult
    data object Failed : UndoResult
}
