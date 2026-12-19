package vn.sothuchi.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.TransactionSource

@Composable
fun HistoryTab(
    history: List<LedgerEntry>,
    personNames: Map<Long, String>,
    busy: Boolean,
    onOpenManualEntry: () -> Unit,
    onEditLedger: (Long, TransactionSource, Direction, BasicCategory?, Long, String?, Long) -> Unit,
    onDeleteLedger: (Long) -> Unit,
    onDeleteDebtPosting: (Long) -> Unit,
    onDeleteTransferGroup: (Long) -> Unit,
) {
    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var deletingEntry by remember { mutableStateOf<LedgerEntry?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(onClick = onOpenManualEntry, enabled = !busy) {
                Text(stringResource(R.string.action_add_transaction))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.empty_history),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = history, key = { it.id }) { entry ->
                    HistoryRow(
                        entry = entry,
                        personName = entry.personId?.let { personNames[it] },
                        enabled = !busy,
                        onEdit = { editingEntry = entry },
                        onDelete = { deletingEntry = entry },
                    )
                }
            }
        }
    }

    editingEntry?.let { entry ->
        EditLedgerDialog(
            entry = entry,
            busy = busy,
            onDismiss = { editingEntry = null },
            onSave = { id, source, direction, category, amount, note, time ->
                editingEntry = null
                onEditLedger(id, source, direction, category, amount, note, time)
            },
        )
    }

    deletingEntry?.let { entry ->
        val isTransfer = entry.isTransferGroupRow()
        val isDebt = entry.kind.isDebt
        val titleRes = when {
            isTransfer -> R.string.delete_transfer_dialog_title
            isDebt -> R.string.delete_debt_dialog_title
            else -> R.string.delete_ledger_dialog_title
        }
        val messageRes = when {
            isTransfer -> R.string.delete_transfer_dialog_message
            isDebt -> R.string.delete_debt_dialog_message
            else -> R.string.delete_ledger_dialog_message
        }
        AlertDialog(
            onDismissRequest = { if (!busy) deletingEntry = null },
            title = { Text(stringResource(titleRes)) },
            text = {
                Text(
                    stringResource(
                        messageRes,
                        stringResource(R.string.amount_with_unit, Money.formatVnd(entry.amountVnd)),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingEntry = null
                        when {
                            isTransfer -> onDeleteTransferGroup(entry.id)
                            isDebt -> onDeleteDebtPosting(entry.id)
                            else -> onDeleteLedger(entry.id)
                        }
                    },
                    enabled = !busy,
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingEntry = null }, enabled = !busy) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun HistoryRow(
    entry: LedgerEntry,
    personName: String?,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(entry.displayKindLabelRes()),
                    style = MaterialTheme.typography.labelLarge,
                    color = when (entry.kind) {
                        LedgerKind.INCOME -> MaterialTheme.colorScheme.primary
                        LedgerKind.EXPENSE -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    text = stringResource(R.string.amount_with_unit, Money.formatVnd(entry.amountVnd)),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(entry.source.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = DraftFormatters.formatOccurredAt(entry.occurredAtEpochMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (personName != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.person_with_value, personName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.category?.let { category ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(category.labelRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.note?.let { note ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.note_with_value, note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.isGenericEditable()) {
                    TextButton(onClick = onEdit, enabled = enabled) {
                        Text(stringResource(R.string.action_edit))
                    }
                }
                TextButton(onClick = onDelete, enabled = enabled) {
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }
}
