package vn.sothuchi.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.OpeningBalanceInput
import vn.sothuchi.domain.OpeningBalanceParseResult
import vn.sothuchi.domain.TransactionSource

@Composable
fun BalanceTab(
    balances: List<AccountBalance>,
    busy: Boolean,
    onSaveOpeningBalance: (TransactionSource, Long) -> Unit,
    onOpenTransfer: () -> Unit,
) {
    var editingSource by remember { mutableStateOf<TransactionSource?>(null) }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "transfer_action") {
            Button(
                onClick = onOpenTransfer,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_transfer))
            }
        }
        items(items = balances, key = { it.account.source.name }) { balance ->
            AccountBalanceCard(
                balance = balance,
                onEditOpening = { editingSource = balance.account.source },
            )
        }
    }
    val editing = editingSource?.let { source ->
        balances.firstOrNull { it.account.source == source }
    }
    if (editing != null) {
        OpeningBalanceDialog(
            balance = editing,
            onDismiss = { editingSource = null },
            onSave = { value ->
                onSaveOpeningBalance(editing.account.source, value)
                editingSource = null
            },
        )
    }
}

@Composable
private fun AccountBalanceCard(
    balance: AccountBalance,
    onEditOpening: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Text(
                text = stringResource(balance.account.source.labelRes()),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.opening_balance_with_unit,
                        Money.formatVnd(balance.account.openingBalanceVnd),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onEditOpening) {
                    Text(stringResource(R.string.action_edit))
                }
            }
            Text(
                text = stringResource(
                    R.string.derived_balance_with_unit,
                    Money.formatVnd(balance.derivedVnd),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val reportedVnd = balance.reportedVnd
            val reportedAt = balance.reportedAtEpochMs
            if (reportedVnd != null && reportedAt != null) {
                Text(
                    text = stringResource(
                        R.string.reported_balance_label,
                        Money.formatVnd(reportedVnd),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = DraftFormatters.formatOccurredAt(reportedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(R.string.reported_balance_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OpeningBalanceDialog(
    balance: AccountBalance,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
) {
    var input by rememberSaveable(balance.account.source.name) {
        mutableStateOf(balance.account.openingBalanceVnd.toString())
    }
    val parsed = OpeningBalanceInput.parse(input)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.opening_balance_dialog_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    isError = parsed is OpeningBalanceParseResult.Invalid,
                    label = { Text(stringResource(R.string.opening_balance_input_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (parsed is OpeningBalanceParseResult.Invalid) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.opening_balance_error_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    (parsed as? OpeningBalanceParseResult.Valid)?.let { onSave(it.valueVnd) }
                },
                enabled = parsed is OpeningBalanceParseResult.Valid,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
