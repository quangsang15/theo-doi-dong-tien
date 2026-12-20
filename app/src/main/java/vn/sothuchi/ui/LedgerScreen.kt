package vn.sothuchi.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Person
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.SnapshotInfo
import vn.sothuchi.domain.TransactionSource

enum class MainTab {
    INBOX,
    BALANCE,
    HISTORY,
    DEBT,
    BACKUP,
}

@Composable
fun LedgerScreen(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    inbox: List<DraftRecord>,
    skipped: List<DraftRecord>,
    balances: List<AccountBalance>,
    history: List<LedgerEntry>,
    persons: List<Person>,
    debtSummaries: List<PersonDebt>,
    listenerGranted: Boolean,
    pendingDraftIds: Set<Long>,
    busy: Boolean,
    message: LedgerMessage?,
    undoAvailable: Boolean,
    importPreview: ImportPreviewState?,
    snapshots: List<SnapshotInfo>,
    onConfirm: (Long, Direction, String?) -> Unit,
    onConfirmDebt: (Long, LedgerKind, String?, Long?, String?) -> Unit,
    onSkip: (Long) -> Unit,
    onRestoreSkipped: (Long) -> Unit,
    onDeleteDraft: (Long) -> Unit,
    onEditDraft: (Long, Long, Direction, String?) -> Unit,
    onAddManualEntry: (Direction, TransactionSource, BasicCategory, Long, String?, Long) -> Unit,
    onEditLedger: (Long, TransactionSource, Direction, BasicCategory?, Long, String?, Long) -> Unit,
    onDeleteLedger: (Long) -> Unit,
    onAddDebtPosting: (LedgerKind, TransactionSource, Long, Long, String?, Long?, String?) -> Unit,
    onAddTransfer: (TransactionSource, TransactionSource, Long, Long?, Long, String?) -> Unit,
    onDeleteDebtPosting: (Long) -> Unit,
    onDeleteTransferGroup: (Long) -> Unit,
    onUndo: () -> Unit,
    onSaveOpeningBalance: (TransactionSource, Long) -> Unit,
    onDismissImportPreview: () -> Unit,
    onConfirmImport: () -> Unit,
    onRestoreSnapshot: (SnapshotInfo) -> Unit,
    onRefreshSnapshots: () -> Unit,
    onExportConfirmed: () -> Unit,
    onImportFileRequested: () -> Unit,
) {
    var showManualEntry by rememberSaveable { mutableStateOf(false) }
    var showTransferDialog by rememberSaveable { mutableStateOf(false) }
    var debtDialogKindName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSourceKey by rememberSaveable { mutableStateOf(TransactionSource.VCB.storageKey) }
    var showAccountPicker by rememberSaveable { mutableStateOf(false) }
    val selectedSource = TransactionSource.fromStorageKey(selectedSourceKey) ?: TransactionSource.VCB
    val personNames = persons.associate { it.id to it.name }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Text(
                text = stringResource(R.string.inbox_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                MainTab.entries.forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(stringResource(tab.labelRes())) },
                    )
                }
            }
            if (message != null) {
                Text(
                    text = stringResource(message.res),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (undoAvailable) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.undo_available),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onUndo, enabled = !busy) {
                        Text(stringResource(R.string.action_undo))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (selectedTab) {
                    MainTab.INBOX -> DraftInboxScreen(
                        drafts = inbox,
                        skipped = skipped,
                        debts = debtSummaries,
                        balances = balances,
                        selectedSource = selectedSource,
                        onOpenAccountPicker = { showAccountPicker = true },
                        listenerGranted = listenerGranted,
                        pendingDraftIds = pendingDraftIds,
                        busy = busy,
                        onConfirm = onConfirm,
                        onConfirmDebt = onConfirmDebt,
                        onSkip = onSkip,
                        onRestoreSkipped = onRestoreSkipped,
                        onDeleteDraft = onDeleteDraft,
                        onEditDraft = onEditDraft,
                        onOpenManualEntry = { showManualEntry = true },
                    )
                    MainTab.BALANCE -> BalanceTab(
                        balances = balances,
                        busy = busy,
                        onSaveOpeningBalance = onSaveOpeningBalance,
                        onOpenTransfer = { showTransferDialog = true },
                    )
                    MainTab.HISTORY -> HistoryTab(
                        history = history,
                        personNames = personNames,
                        busy = busy,
                        onOpenManualEntry = { showManualEntry = true },
                        onEditLedger = onEditLedger,
                        onDeleteLedger = onDeleteLedger,
                        onDeleteDebtPosting = onDeleteDebtPosting,
                        onDeleteTransferGroup = onDeleteTransferGroup,
                    )
                    MainTab.DEBT -> DebtTab(
                        debts = debtSummaries,
                        busy = busy,
                        onOpenEntry = { kind -> debtDialogKindName = kind.name },
                    )
                    MainTab.BACKUP -> BackupTab(
                        snapshots = snapshots,
                        busy = busy,
                        onExportConfirmed = onExportConfirmed,
                        onImportFileRequested = onImportFileRequested,
                        onRestoreSnapshot = onRestoreSnapshot,
                        onRefreshSnapshots = onRefreshSnapshots,
                    )
                }
            }
        }
    }

    if (showAccountPicker) {
        AccountPickerDialog(
            selectedSource = selectedSource,
            balances = balances,
            onSelect = { source ->
                selectedSourceKey = source.storageKey
                showAccountPicker = false
            },
            onDismiss = { showAccountPicker = false },
        )
    }

    if (showManualEntry) {
        ManualEntryDialog(
            busy = busy,
            onDismiss = { showManualEntry = false },
            onSave = { direction, source, category, amount, note, time ->
                showManualEntry = false
                onAddManualEntry(direction, source, category, amount, note, time)
            },
        )
    }

    if (showTransferDialog) {
        TransferDialog(
            busy = busy,
            onDismiss = { showTransferDialog = false },
            onSave = { from, to, amount, fee, time, note ->
                showTransferDialog = false
                onAddTransfer(from, to, amount, fee, time, note)
            },
        )
    }

    val debtKind = debtDialogKindName?.let { name ->
        LedgerKind.entries.firstOrNull { it.name == name && it.isDebt }
    }
    if (debtKind != null) {
        DebtEntryDialog(
            kind = debtKind,
            debts = debtSummaries,
            busy = busy,
            onDismiss = { debtDialogKindName = null },
            onSave = { kind, source, amount, time, note, existingPersonId, newPersonName ->
                debtDialogKindName = null
                onAddDebtPosting(kind, source, amount, time, note, existingPersonId, newPersonName)
            },
        )
    }

    importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            busy = busy,
            onDismiss = onDismissImportPreview,
            onConfirm = onConfirmImport,
        )
    }
}

private fun MainTab.labelRes(): Int = when (this) {
    MainTab.INBOX -> R.string.tab_inbox
    MainTab.BALANCE -> R.string.tab_balance
    MainTab.HISTORY -> R.string.tab_history
    MainTab.DEBT -> R.string.tab_debt
    MainTab.BACKUP -> R.string.tab_backup
}
