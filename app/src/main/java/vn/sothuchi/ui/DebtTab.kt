package vn.sothuchi.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vn.sothuchi.R
import vn.sothuchi.domain.DebtCalculator
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.PersonDebt

@Composable
fun DebtTab(
    debts: List<PersonDebt>,
    busy: Boolean,
    onOpenEntry: (LedgerKind) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LedgerKind.DEBT_KINDS.forEach { kind ->
                Button(
                    onClick = { onOpenEntry(kind) },
                    enabled = !busy,
                ) {
                    Text(stringResource(kind.actionLabelRes()))
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (debts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.empty_debt),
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
                items(items = debts, key = { it.personId }) { debt ->
                    PersonDebtCard(debt = debt)
                }
            }
        }
    }
}

@Composable
private fun PersonDebtCard(debt: PersonDebt) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Text(
                text = debt.name,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.debt_receivable_with_unit,
                    Money.formatVnd(debt.receivableVnd),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(
                    R.string.debt_payable_with_unit,
                    Money.formatVnd(debt.payableVnd),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
