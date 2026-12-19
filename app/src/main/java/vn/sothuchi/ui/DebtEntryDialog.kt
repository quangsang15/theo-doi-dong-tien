package vn.sothuchi.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import vn.sothuchi.R
import vn.sothuchi.domain.DateTimeInput
import vn.sothuchi.domain.DebtInputError
import vn.sothuchi.domain.DebtInputValidation
import vn.sothuchi.domain.DebtInputValidator
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.NoteNormalization
import vn.sothuchi.domain.NoteNormalizer
import vn.sothuchi.domain.PersonDebt
import vn.sothuchi.domain.TransactionSource

@Composable
fun DebtEntryDialog(
    kind: LedgerKind,
    debts: List<PersonDebt>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        existingPersonId: Long?,
        newPersonName: String?,
    ) -> Unit,
) {
    val zoneId = remember { ZoneId.systemDefault() }
    var sourceKey by rememberSaveable(kind.name) { mutableStateOf(TransactionSource.VCB.storageKey) }
    var selectedPersonId by rememberSaveable(kind.name) { mutableStateOf(0L) }
    var newPersonText by rememberSaveable(kind.name) { mutableStateOf("") }
    var amountText by rememberSaveable(kind.name) { mutableStateOf("") }
    var noteText by rememberSaveable(kind.name) { mutableStateOf("") }
    var timeText by rememberSaveable(kind.name) {
        mutableStateOf(DateTimeInput.format(System.currentTimeMillis(), zoneId))
    }

    val allowsNewPerson = kind == LedgerKind.DEBT_LENDING || kind == LedgerKind.DEBT_BORROWING
    val eligiblePersons = when (kind) {
        LedgerKind.DEBT_COLLECT -> debts.filter { it.receivableVnd > 0L }
        LedgerKind.DEBT_REPAY -> debts.filter { it.payableVnd > 0L }
        else -> debts
    }
    val selectedPerson = debts.firstOrNull { it.personId == selectedPersonId }
    val source = TransactionSource.fromStorageKey(sourceKey)
    val existingPersonId = selectedPersonId.takeIf { it > 0L }
    val validation = DebtInputValidator.validate(
        kind = kind,
        source = source,
        rawAmount = amountText,
        rawNote = noteText,
        rawTime = timeText,
        zoneId = zoneId,
        existingPersonId = existingPersonId,
        rawNewPersonName = newPersonText,
    )
    val error = (validation as? DebtInputValidation.Invalid)?.error
    val noteNormalization = NoteNormalizer.normalize(noteText)
    val validEntry = (validation as? DebtInputValidation.Valid)?.entry
    val remainingVnd: Long? = when (kind) {
        LedgerKind.DEBT_COLLECT -> selectedPerson?.receivableVnd
        LedgerKind.DEBT_REPAY -> selectedPerson?.payableVnd
        else -> null
    }
    val exceedsRemaining = validEntry != null && remainingVnd != null && validEntry.amountVnd > remainingVnd
    val remainingText = remainingVnd?.let { Money.formatVnd(it) }
    val quickPicks = stringArrayResource(R.array.note_quick_picks)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(kind.actionLabelRes())) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.field_person),
                    style = MaterialTheme.typography.labelMedium,
                )
                if (eligiblePersons.isEmpty()) {
                    Text(
                        text = stringResource(R.string.debt_no_eligible_person),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        eligiblePersons.forEach { person ->
                            FilterChip(
                                selected = selectedPersonId == person.personId,
                                onClick = {
                                    selectedPersonId = person.personId
                                    newPersonText = ""
                                },
                                enabled = !busy,
                                label = { Text(person.name) },
                            )
                        }
                    }
                }
                if (allowsNewPerson) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = newPersonText,
                        onValueChange = {
                            newPersonText = it
                            if (it.isNotBlank()) selectedPersonId = 0L
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        singleLine = true,
                        label = { Text(stringResource(R.string.field_new_person)) },
                    )
                }
                if (error == DebtInputError.MISSING_PERSON) {
                    FieldError(stringResource(R.string.error_person_required))
                } else if (error == DebtInputError.INVALID_PERSON_NAME) {
                    FieldError(stringResource(R.string.error_person_invalid))
                } else if (error == DebtInputError.NEW_PERSON_NOT_ALLOWED) {
                    FieldError(stringResource(R.string.error_new_person_not_allowed))
                } else if (error == DebtInputError.AMBIGUOUS_PERSON) {
                    FieldError(stringResource(R.string.error_person_ambiguous))
                }
                if (selectedPerson != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.debt_person_remaining,
                            selectedPerson.name,
                            Money.formatVnd(selectedPerson.receivableVnd),
                            Money.formatVnd(selectedPerson.payableVnd),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.field_account),
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransactionSource.entries.forEach { item ->
                        FilterChip(
                            selected = source == item,
                            onClick = { sourceKey = item.storageKey },
                            enabled = !busy,
                            label = { Text(stringResource(item.labelRes())) },
                        )
                    }
                }
                if (error == DebtInputError.MISSING_ACCOUNT) {
                    FieldError(stringResource(R.string.error_account_required))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = error == DebtInputError.INVALID_AMOUNT || exceedsRemaining,
                    label = { Text(stringResource(R.string.field_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error == DebtInputError.INVALID_AMOUNT) {
                    FieldError(stringResource(R.string.error_amount_invalid))
                } else if (exceedsRemaining && remainingText != null) {
                    val messageRes = if (kind == LedgerKind.DEBT_COLLECT) {
                        R.string.error_debt_exceeds_receivable
                    } else {
                        R.string.error_debt_exceeds_payable
                    }
                    FieldError(stringResource(messageRes, remainingText))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = noteNormalization is NoteNormalization.Rejected,
                    label = { Text(stringResource(R.string.note_label)) },
                )
                if (noteNormalization is NoteNormalization.Rejected) {
                    FieldError(stringResource(noteErrorRes(noteNormalization.reason)))
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.note_quick_pick_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickPicks.forEach { phrase ->
                        SuggestionChip(
                            onClick = { noteText = phrase },
                            enabled = !busy,
                            label = { Text(phrase) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { timeText = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    isError = error == DebtInputError.INVALID_TIME,
                    label = { Text(stringResource(R.string.field_time)) },
                )
                if (error == DebtInputError.INVALID_TIME) {
                    FieldError(stringResource(R.string.error_time_invalid))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val entry = validEntry ?: return@TextButton
                    if (exceedsRemaining) return@TextButton
                    onSave(
                        entry.kind,
                        entry.source,
                        entry.amountVnd,
                        entry.occurredAtEpochMs,
                        entry.note,
                        entry.existingPersonId,
                        entry.newPersonName,
                    )
                },
                enabled = !busy && validEntry != null && !exceedsRemaining,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}
