package vn.sothuchi.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.sothuchi.R
import vn.sothuchi.data.BoundedStreams
import vn.sothuchi.data.DraftRepository
import vn.sothuchi.data.LedgerReadRepository
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.AddDebtResult
import vn.sothuchi.domain.AddEntryResult
import vn.sothuchi.domain.AddTransferResult
import vn.sothuchi.domain.BackupCodec
import vn.sothuchi.domain.BackupCounts
import vn.sothuchi.domain.BackupDecodeResult
import vn.sothuchi.domain.BackupError
import vn.sothuchi.domain.BackupRepository
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.ConfirmResult
import vn.sothuchi.domain.DebtConfirmResult
import vn.sothuchi.domain.DebtRejection
import vn.sothuchi.domain.DebtTransferRepository
import vn.sothuchi.domain.DeleteDebtResult
import vn.sothuchi.domain.DeleteDraftResult
import vn.sothuchi.domain.DeleteLedgerResult
import vn.sothuchi.domain.DeleteTransferResult
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.EditDraftResult
import vn.sothuchi.domain.EditLedgerResult
import vn.sothuchi.domain.ExportBackupResult
import vn.sothuchi.domain.ImportBackupResult
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.LedgerRepository
import vn.sothuchi.domain.OpeningBalanceSaveResult
import vn.sothuchi.domain.Person
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.RestoreSkippedResult
import vn.sothuchi.domain.SkipResult
import vn.sothuchi.domain.SnapshotInfo
import vn.sothuchi.domain.TransactionSource
import vn.sothuchi.domain.UndoAction
import vn.sothuchi.domain.UndoResult
import vn.sothuchi.domain.UndoSlot
import vn.sothuchi.domain.ValidatedBackup

enum class LedgerMessage(val res: Int, val isError: Boolean) {
    ACTION_FAILED(R.string.action_failed, true),
    MANUAL_SAVED(R.string.msg_manual_saved, false),
    LEDGER_UPDATED(R.string.msg_ledger_updated, false),
    LEDGER_DELETED(R.string.msg_ledger_deleted, false),
    DEBT_SAVED(R.string.msg_debt_saved, false),
    TRANSFER_SAVED(R.string.msg_transfer_saved, false),
    DEBT_EXCEEDS_RECEIVABLE(R.string.msg_debt_exceeds_receivable, true),
    DEBT_EXCEEDS_PAYABLE(R.string.msg_debt_exceeds_payable, true),
    DEBT_DELETE_DEPENDENT(R.string.msg_debt_delete_dependent, true),
    DRAFT_UPDATED(R.string.msg_draft_updated, false),
    DRAFT_DELETED(R.string.msg_draft_deleted, false),
    DRAFT_SKIPPED(R.string.msg_draft_skipped, false),
    DRAFT_RESTORED(R.string.msg_draft_restored, false),
    UNDO_DONE(R.string.msg_undo_done, false),
    EXPORT_OK(R.string.msg_export_ok, false),
    EXPORT_FAILED(R.string.msg_export_failed, true),
    IMPORT_OK(R.string.msg_import_ok, false),
    IMPORT_FAILED(R.string.msg_import_failed, true),
    IMPORT_INVALID(R.string.msg_import_invalid, true),
    IMPORT_TOO_LARGE(R.string.msg_import_too_large, true),
}

data class ImportPreviewState(
    val validated: ValidatedBackup,
    val localCounts: BackupCounts?,
    val sourceSnapshotName: String?,
    val format: String = BackupCodec.FORMAT,
    val version: Long = validated.sourceVersion,
)

class LedgerViewModel(
    draftRepository: DraftRepository,
    ledgerReadRepository: LedgerReadRepository,
    private val ledgerRepository: LedgerRepository,
    private val backupRepository: BackupRepository,
    private val debtTransferRepository: DebtTransferRepository,
) : ViewModel() {

    val inbox: StateFlow<List<DraftRecord>> = draftRepository.observeInbox()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val skipped: StateFlow<List<DraftRecord>> = draftRepository.observeSkipped()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accountBalances: StateFlow<List<AccountBalance>> = ledgerReadRepository.observeAccountBalances()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<LedgerEntry>> = ledgerReadRepository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val persons: StateFlow<List<Person>> = ledgerReadRepository.observePersons()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val debtSummaries: StateFlow<List<PersonDebt>> = ledgerReadRepository.observeDebtSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _pendingDraftIds = MutableStateFlow<Set<Long>>(emptySet())
    val pendingDraftIds: StateFlow<Set<Long>> = _pendingDraftIds.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<LedgerMessage?>(null)
    val message: StateFlow<LedgerMessage?> = _message.asStateFlow()

    private val undoSlot = UndoSlot()
    private val _undoAction = MutableStateFlow<UndoAction?>(null)
    val undoAction: StateFlow<UndoAction?> = _undoAction.asStateFlow()

    private val _snapshots = MutableStateFlow<List<SnapshotInfo>>(emptyList())
    val snapshots: StateFlow<List<SnapshotInfo>> = _snapshots.asStateFlow()

    private val _importPreview = MutableStateFlow<ImportPreviewState?>(null)
    val importPreview: StateFlow<ImportPreviewState?> = _importPreview.asStateFlow()

    init {
        refreshSnapshots()
    }

    private fun recordUndo(action: UndoAction) {
        undoSlot.record(action)
        _undoAction.value = action
    }

    private fun clearUndo() {
        undoSlot.clear()
        _undoAction.value = null
    }

    private fun runBusy(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (_: Exception) {
                _message.value = LedgerMessage.ACTION_FAILED
            }
            _busy.value = false
        }
    }

    fun confirmDraft(draftId: Long, direction: Direction, rawNote: String?) {
        if (draftId in _pendingDraftIds.value) return
        _pendingDraftIds.update { it + draftId }
        _message.value = null
        viewModelScope.launch {
            val result = try {
                ledgerRepository.confirmDraft(draftId, direction, rawNote)
            } catch (_: Exception) {
                ConfirmResult.Failed
            }
            when (result) {
                is ConfirmResult.Rejected, ConfirmResult.Failed -> {
                    _message.value = LedgerMessage.ACTION_FAILED
                }
                else -> clearUndo()
            }
            _pendingDraftIds.update { it - draftId }
        }
    }

    fun confirmDraftAsDebt(
        draftId: Long,
        kind: LedgerKind,
        rawNote: String?,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ) {
        if (draftId in _pendingDraftIds.value) return
        _pendingDraftIds.update { it + draftId }
        _message.value = null
        viewModelScope.launch {
            val result = try {
                debtTransferRepository.confirmDraftAsDebt(
                    draftId = draftId,
                    kind = kind,
                    rawNote = rawNote,
                    existingPersonId = existingPersonId,
                    rawNewPersonName = rawNewPersonName,
                )
            } catch (_: Exception) {
                DebtConfirmResult.Failed
            }
            when (result) {
                is DebtConfirmResult.Posted -> {
                    clearUndo()
                    _message.value = LedgerMessage.DEBT_SAVED
                }
                DebtConfirmResult.AlreadyConfirmed -> clearUndo()
                is DebtConfirmResult.Rejected -> {
                    _message.value = when (result.reason) {
                        DebtRejection.EXCEEDS_RECEIVABLE -> LedgerMessage.DEBT_EXCEEDS_RECEIVABLE
                        DebtRejection.EXCEEDS_PAYABLE -> LedgerMessage.DEBT_EXCEEDS_PAYABLE
                        else -> LedgerMessage.ACTION_FAILED
                    }
                }
                DebtConfirmResult.Failed -> _message.value = LedgerMessage.ACTION_FAILED
            }
            _pendingDraftIds.update { it - draftId }
        }
    }

    fun skipDraft(draftId: Long) {
        if (draftId in _pendingDraftIds.value) return
        _pendingDraftIds.update { it + draftId }
        _message.value = null
        viewModelScope.launch {
            val result = try {
                ledgerRepository.skipDraft(draftId)
            } catch (_: Exception) {
                SkipResult.Failed
            }
            when (result) {
                SkipResult.Skipped -> {
                    recordUndo(UndoAction.RestoreSkippedDraft(draftId))
                    _message.value = LedgerMessage.DRAFT_SKIPPED
                }
                SkipResult.AlreadySkipped -> Unit
                is SkipResult.Rejected, SkipResult.Failed -> {
                    _message.value = LedgerMessage.ACTION_FAILED
                }
            }
            _pendingDraftIds.update { it - draftId }
        }
    }

    fun restoreSkippedDraft(draftId: Long) {
        runBusy {
            val result = try {
                ledgerRepository.restoreSkippedDraft(draftId)
            } catch (_: Exception) {
                RestoreSkippedResult.Failed
            }
            when (result) {
                RestoreSkippedResult.Restored -> {
                    recordUndo(UndoAction.SkipDraft(draftId))
                    _message.value = LedgerMessage.DRAFT_RESTORED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun addManualEntry(
        direction: Direction,
        source: TransactionSource,
        category: BasicCategory,
        amountVnd: Long,
        rawNote: String?,
        occurredAtEpochMs: Long,
    ) {
        runBusy {
            val result = try {
                ledgerRepository.addManualEntry(
                    source = source,
                    direction = direction,
                    category = category,
                    amountVnd = amountVnd,
                    rawNote = rawNote,
                    occurredAtEpochMs = occurredAtEpochMs,
                )
            } catch (_: Exception) {
                AddEntryResult.Failed
            }
            when (result) {
                is AddEntryResult.Added -> {
                    clearUndo()
                    _message.value = LedgerMessage.MANUAL_SAVED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun editLedgerEntry(
        id: Long,
        source: TransactionSource,
        direction: Direction,
        category: BasicCategory?,
        amountVnd: Long,
        rawNote: String?,
        occurredAtEpochMs: Long,
    ) {
        runBusy {
            val result = try {
                ledgerRepository.editLedgerEntry(
                    id = id,
                    source = source,
                    direction = direction,
                    category = category,
                    amountVnd = amountVnd,
                    rawNote = rawNote,
                    occurredAtEpochMs = occurredAtEpochMs,
                )
            } catch (_: Exception) {
                EditLedgerResult.Failed
            }
            when (result) {
                is EditLedgerResult.Edited -> {
                    recordUndo(UndoAction.RestoreEditedLedger(result.previous))
                    _message.value = LedgerMessage.LEDGER_UPDATED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun deleteLedgerEntry(id: Long) {
        runBusy {
            val result = try {
                ledgerRepository.deleteLedgerEntry(id)
            } catch (_: Exception) {
                DeleteLedgerResult.Failed
            }
            when (result) {
                is DeleteLedgerResult.Deleted -> {
                    recordUndo(UndoAction.RestoreDeletedLedger(result.previous))
                    _message.value = LedgerMessage.LEDGER_DELETED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun addDebtPosting(
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        rawNote: String?,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ) {
        runBusy {
            val result = try {
                debtTransferRepository.addDebtPosting(
                    kind = kind,
                    source = source,
                    amountVnd = amountVnd,
                    occurredAtEpochMs = occurredAtEpochMs,
                    rawNote = rawNote,
                    existingPersonId = existingPersonId,
                    rawNewPersonName = rawNewPersonName,
                )
            } catch (_: Exception) {
                AddDebtResult.Failed
            }
            when (result) {
                is AddDebtResult.Added -> {
                    clearUndo()
                    _message.value = LedgerMessage.DEBT_SAVED
                }
                is AddDebtResult.Rejected -> {
                    _message.value = when (result.reason) {
                        DebtRejection.EXCEEDS_RECEIVABLE -> LedgerMessage.DEBT_EXCEEDS_RECEIVABLE
                        DebtRejection.EXCEEDS_PAYABLE -> LedgerMessage.DEBT_EXCEEDS_PAYABLE
                        else -> LedgerMessage.ACTION_FAILED
                    }
                }
                AddDebtResult.Failed -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun addTransfer(
        from: TransactionSource,
        to: TransactionSource,
        amountVnd: Long,
        feeVnd: Long?,
        occurredAtEpochMs: Long,
        rawNote: String?,
    ) {
        runBusy {
            val result = try {
                debtTransferRepository.addTransfer(
                    fromSource = from,
                    toSource = to,
                    amountVnd = amountVnd,
                    feeVnd = feeVnd,
                    occurredAtEpochMs = occurredAtEpochMs,
                    rawNote = rawNote,
                )
            } catch (_: Exception) {
                AddTransferResult.Failed
            }
            when (result) {
                is AddTransferResult.Added -> {
                    clearUndo()
                    _message.value = LedgerMessage.TRANSFER_SAVED
                }
                is AddTransferResult.Rejected -> _message.value = LedgerMessage.ACTION_FAILED
                AddTransferResult.Failed -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun deleteDebtPosting(id: Long) {
        runBusy {
            val result = try {
                debtTransferRepository.deleteDebtPosting(id)
            } catch (_: Exception) {
                DeleteDebtResult.Failed
            }
            when (result) {
                is DeleteDebtResult.Deleted -> {
                    recordUndo(UndoAction.RestoreDeletedDebtPosting(result.entry))
                    _message.value = LedgerMessage.LEDGER_DELETED
                }
                is DeleteDebtResult.Rejected -> {
                    _message.value = if (result.reason == DebtRejection.DEPENDENT_POSTINGS) {
                        LedgerMessage.DEBT_DELETE_DEPENDENT
                    } else {
                        LedgerMessage.ACTION_FAILED
                    }
                }
                DeleteDebtResult.Failed -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun deleteTransferGroup(rowId: Long) {
        runBusy {
            val result = try {
                debtTransferRepository.deleteTransferGroup(rowId)
            } catch (_: Exception) {
                DeleteTransferResult.Failed
            }
            when (result) {
                is DeleteTransferResult.Deleted -> {
                    recordUndo(
                        UndoAction.RestoreDeletedTransferGroup(
                            transferId = result.transferId,
                            rows = result.rows,
                        ),
                    )
                    _message.value = LedgerMessage.LEDGER_DELETED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun editDraft(id: Long, amountVnd: Long, direction: Direction, rawNote: String?) {
        runBusy {
            val result = try {
                ledgerRepository.editDraft(id, amountVnd, direction, rawNote)
            } catch (_: Exception) {
                EditDraftResult.Failed
            }
            when (result) {
                is EditDraftResult.Edited -> {
                    recordUndo(UndoAction.RestoreEditedDraft(result.previous))
                    _message.value = LedgerMessage.DRAFT_UPDATED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun deleteDraft(id: Long) {
        runBusy {
            val result = try {
                ledgerRepository.deleteDraft(id)
            } catch (_: Exception) {
                DeleteDraftResult.Failed
            }
            when (result) {
                is DeleteDraftResult.Deleted -> {
                    recordUndo(UndoAction.RestoreDeletedDraft(result.previous))
                    _message.value = LedgerMessage.DRAFT_DELETED
                }
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun setOpeningBalance(source: TransactionSource, valueVnd: Long) {
        _message.value = null
        viewModelScope.launch {
            val result = try {
                ledgerRepository.setOpeningBalance(source, valueVnd)
            } catch (_: Exception) {
                OpeningBalanceSaveResult.Failed
            }
            when (result) {
                OpeningBalanceSaveResult.Saved -> clearUndo()
                else -> _message.value = LedgerMessage.ACTION_FAILED
            }
        }
    }

    fun performUndo() {
        val action = undoSlot.current ?: return
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            val ok = try {
                when (action) {
                    is UndoAction.RestoreEditedLedger ->
                        ledgerRepository.undoEditLedger(action.previous) == UndoResult.Restored
                    is UndoAction.RestoreDeletedLedger ->
                        ledgerRepository.undoDeleteLedger(action.entry) == UndoResult.Restored
                    is UndoAction.RestoreEditedDraft ->
                        ledgerRepository.undoEditDraft(action.previous) == UndoResult.Restored
                    is UndoAction.RestoreDeletedDraft ->
                        ledgerRepository.undoDeleteDraft(action.snapshot) == UndoResult.Restored
                    is UndoAction.RestoreSkippedDraft ->
                        ledgerRepository.restoreSkippedDraft(action.draftId) == RestoreSkippedResult.Restored
                    is UndoAction.SkipDraft ->
                        ledgerRepository.skipDraft(action.draftId) == SkipResult.Skipped
                    is UndoAction.RestoreDeletedDebtPosting ->
                        debtTransferRepository.undoDeleteDebtPosting(action.entry) == UndoResult.Restored
                    is UndoAction.RestoreDeletedTransferGroup ->
                        debtTransferRepository.undoDeleteTransferGroup(action.rows) == UndoResult.Restored
                }
            } catch (_: Exception) {
                false
            }
            clearUndo()
            _message.value = if (ok) LedgerMessage.UNDO_DONE else LedgerMessage.ACTION_FAILED
            _busy.value = false
        }
    }

    fun refreshSnapshots() {
        viewModelScope.launch {
            val list = try {
                withContext(Dispatchers.IO) { backupRepository.listSnapshots() }
            } catch (_: Exception) {
                emptyList()
            }
            _snapshots.value = list
        }
    }

    fun exportTo(resolver: ContentResolver, uri: Uri) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            val ok = try {
                when (val export = withContext(Dispatchers.IO) { backupRepository.buildExport() }) {
                    is ExportBackupResult.Success -> withContext(Dispatchers.IO) {
                        val stream = resolver.openOutputStream(uri, "wt")
                        if (stream == null) {
                            false
                        } else {
                            stream.use {
                                it.write(export.bytes)
                                it.flush()
                            }
                            true
                        }
                    }
                    ExportBackupResult.Failed -> false
                }
            } catch (_: Exception) {
                false
            }
            _message.value = if (ok) LedgerMessage.EXPORT_OK else LedgerMessage.EXPORT_FAILED
            _busy.value = false
        }
    }

    fun loadImportFrom(resolver: ContentResolver, uri: Uri) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        BoundedStreams.readBounded(input, BackupCodec.MAX_BACKUP_BYTES)
                    }
                }
                if (bytes == null) {
                    _message.value = LedgerMessage.IMPORT_TOO_LARGE
                } else {
                    when (val decoded = backupRepository.validatePayload(bytes)) {
                        is BackupDecodeResult.Success -> {
                            val local = withContext(Dispatchers.IO) { backupRepository.localCounts() }
                            _importPreview.value = ImportPreviewState(
                                validated = decoded.validated,
                                localCounts = local,
                                sourceSnapshotName = null,
                            )
                        }
                        is BackupDecodeResult.Failure -> {
                            _message.value = if (decoded.error == BackupError.TOO_LARGE) {
                                LedgerMessage.IMPORT_TOO_LARGE
                            } else {
                                LedgerMessage.IMPORT_INVALID
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                _message.value = LedgerMessage.IMPORT_INVALID
            }
            _busy.value = false
        }
    }

    fun prepareSnapshotRestore(info: SnapshotInfo) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            try {
                val decoded = withContext(Dispatchers.IO) { backupRepository.validateSnapshot(info.name) }
                when (decoded) {
                    is BackupDecodeResult.Success -> {
                        val local = withContext(Dispatchers.IO) { backupRepository.localCounts() }
                        _importPreview.value = ImportPreviewState(
                            validated = decoded.validated,
                            localCounts = local,
                            sourceSnapshotName = info.name,
                        )
                    }
                    is BackupDecodeResult.Failure -> {
                        _message.value = if (decoded.error == BackupError.TOO_LARGE) {
                            LedgerMessage.IMPORT_TOO_LARGE
                        } else {
                            LedgerMessage.IMPORT_INVALID
                        }
                    }
                }
            } catch (_: Exception) {
                _message.value = LedgerMessage.IMPORT_INVALID
            }
            _busy.value = false
        }
    }

    fun dismissImportPreview() {
        _importPreview.value = null
    }

    fun confirmImport() {
        val preview = _importPreview.value ?: return
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        clearUndo()
        _importPreview.value = null
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { backupRepository.importReplace(preview.validated) }
            } catch (_: Exception) {
                ImportBackupResult.Failed
            }
            _message.value = if (result == ImportBackupResult.Imported) {
                LedgerMessage.IMPORT_OK
            } else {
                LedgerMessage.IMPORT_FAILED
            }
            val list = try {
                withContext(Dispatchers.IO) { backupRepository.listSnapshots() }
            } catch (_: Exception) {
                emptyList()
            }
            _snapshots.value = list
            _busy.value = false
        }
    }

    companion object {
        fun factory(
            draftRepository: DraftRepository,
            ledgerReadRepository: LedgerReadRepository,
            ledgerRepository: LedgerRepository,
            backupRepository: BackupRepository,
            debtTransferRepository: DebtTransferRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LedgerViewModel(
                    draftRepository,
                    ledgerReadRepository,
                    ledgerRepository,
                    backupRepository,
                    debtTransferRepository,
                )
            }
        }
    }
}
