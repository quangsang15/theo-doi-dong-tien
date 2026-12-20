package vn.sothuchi

import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.ZoneId
import vn.sothuchi.capture.ListenerAccess
import vn.sothuchi.domain.BackupFileNames
import vn.sothuchi.ui.LedgerScreen
import vn.sothuchi.ui.LedgerViewModel
import vn.sothuchi.ui.MainTab

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SothuchiApp).container
        setContent {
            MaterialTheme {
                val viewModel: LedgerViewModel = viewModel(
                    factory = LedgerViewModel.factory(
                        container.draftRepository,
                        container.ledgerReadRepository,
                        container.ledgerRepository,
                        container.backupRepository,
                        container.debtTransferRepository,
                    ),
                )
                val context = LocalContext.current
                val exportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json"),
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportTo(context.contentResolver, uri)
                    }
                }
                val importLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        viewModel.loadImportFrom(context.contentResolver, uri)
                    }
                }

                val inbox by viewModel.inbox.collectAsStateWithLifecycle()
                val skipped by viewModel.skipped.collectAsStateWithLifecycle()
                val accountBalances by viewModel.accountBalances.collectAsStateWithLifecycle()
                val history by viewModel.history.collectAsStateWithLifecycle()
                val persons by viewModel.persons.collectAsStateWithLifecycle()
                val debtSummaries by viewModel.debtSummaries.collectAsStateWithLifecycle()
                val pendingDraftIds by viewModel.pendingDraftIds.collectAsStateWithLifecycle()
                val busy by viewModel.busy.collectAsStateWithLifecycle()
                val message by viewModel.message.collectAsStateWithLifecycle()
                val undoAction by viewModel.undoAction.collectAsStateWithLifecycle()
                val importPreview by viewModel.importPreview.collectAsStateWithLifecycle()
                val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()
                val listenerGranted = rememberListenerGranted()
                var selectedTabName by rememberSaveable { mutableStateOf(MainTab.INBOX.name) }
                val selectedTab = MainTab.entries.firstOrNull { it.name == selectedTabName }
                    ?: MainTab.INBOX
                LedgerScreen(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTabName = it.name },
                    inbox = inbox,
                    skipped = skipped,
                    balances = accountBalances,
                    history = history,
                    persons = persons,
                    debtSummaries = debtSummaries,
                    listenerGranted = listenerGranted,
                    pendingDraftIds = pendingDraftIds,
                    busy = busy,
                    message = message,
                    undoAvailable = undoAction != null,
                    importPreview = importPreview,
                    snapshots = snapshots,
                    onConfirm = viewModel::confirmDraft,
                    onConfirmDebt = viewModel::confirmDraftAsDebt,
                    onSkip = viewModel::skipDraft,
                    onRestoreSkipped = viewModel::restoreSkippedDraft,
                    onDeleteDraft = viewModel::deleteDraft,
                    onEditDraft = viewModel::editDraft,
                    onAddManualEntry = viewModel::addManualEntry,
                    onEditLedger = viewModel::editLedgerEntry,
                    onDeleteLedger = viewModel::deleteLedgerEntry,
                    onAddDebtPosting = viewModel::addDebtPosting,
                    onAddTransfer = viewModel::addTransfer,
                    onDeleteDebtPosting = viewModel::deleteDebtPosting,
                    onDeleteTransferGroup = viewModel::deleteTransferGroup,
                    onUndo = viewModel::performUndo,
                    onSaveOpeningBalance = viewModel::setOpeningBalance,
                    onDismissImportPreview = viewModel::dismissImportPreview,
                    onConfirmImport = viewModel::confirmImport,
                    onRestoreSnapshot = viewModel::prepareSnapshotRestore,
                    onRefreshSnapshots = viewModel::refreshSnapshots,
                    onExportConfirmed = {
                        val name = BackupFileNames.defaultExportName(
                            System.currentTimeMillis(),
                            ZoneId.systemDefault(),
                        )
                        exportLauncher.launch(name)
                    },
                    onImportFileRequested = {
                        importLauncher.launch(
                            arrayOf("application/json", "text/plain", "application/octet-stream"),
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun rememberListenerGranted(): Boolean {
        var granted by remember { mutableStateOf(false) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    val enabled = Settings.Secure.getString(
                        contentResolver,
                        "enabled_notification_listeners",
                    )
                    granted = ListenerAccess.isGranted(enabled)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        return granted
    }
}
