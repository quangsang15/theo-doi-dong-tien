package vn.sothuchi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.AccountBalance
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.TransactionSource

@Composable
fun InboxBalanceCard(
    selectedSource: TransactionSource,
    balances: List<AccountBalance>,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val balance = balances.firstOrNull { it.account.source == selectedSource }
    val contentColor = Color(SourceBrandColors.textArgb())
    Card(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color(SourceBrandColors.backgroundArgb(selectedSource)),
            contentColor = contentColor,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.inbox_current_balance),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(selectedSource.labelRes()),
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (balance != null) {
                        stringResource(R.string.amount_with_unit, Money.formatVnd(balance.derivedVnd))
                    } else {
                        stringResource(R.string.balance_value_unavailable)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = contentColor,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.inbox_switch_account),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
            )
        }
    }
}

@Composable
fun AccountPickerDialog(
    selectedSource: TransactionSource,
    balances: List<AccountBalance>,
    onSelect: (TransactionSource) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_picker_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TransactionSource.entries.forEach { source ->
                    val balance = balances.firstOrNull { it.account.source == source }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(source) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .background(Color(SourceBrandColors.backgroundArgb(source)), CircleShape),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(source.labelRes()),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = if (balance != null) {
                                    stringResource(R.string.balance_with_unit, Money.formatVnd(balance.derivedVnd))
                                } else {
                                    stringResource(R.string.balance_value_unavailable)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        RadioButton(
                            selected = source == selectedSource,
                            onClick = null,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
